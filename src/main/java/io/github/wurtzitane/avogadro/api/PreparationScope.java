package io.github.wurtzitane.avogadro.api;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.molecule.MoleculeTasks;

/**
 * Prepares molecule models in the background and keeps only the latest result for each named request slot.
 *
 * <p>
 * For example, use the slot name {@code preview} for a screen's current model. Requesting another model in that slot
 * discards the old result, including a result whose callback is already queued. Keep this scope in the screen or
 * controller, and close it when finished to cancel pending work and suppress later callbacks.
 *
 * <p>
 * Preparation builds data on the existing worker pool; it does not register molecules or create OpenGL resources.
 * Supply an executor that runs your result handler on the required client or server thread. This class never chooses a
 * Minecraft thread for you. Callbacks and completion observers run outside the ownership monitor. A callback that
 * already passed its ownership check is in flight and may finish after close; queued obsolete callbacks are suppressed.
 */
public final class PreparationScope implements AutoCloseable {
    /**
     * Latest job by replaceable slot.
     */
    private final Map<String, Job<?>> jobs = new LinkedHashMap<>();
    /**
     * One-way disposal guard.
     */
    private boolean closed;
    /**
     * Creates a group of background requests. Keep it in your screen or controller, and close it when that tool closes.
     */
    public PreparationScope() {}

    /**
     * Runs your builder configuration now, then builds its molecule data on the shared background workers.
     *
     * @param slot replaceable result slot
     * @param id molecule ID
     * @param configure synchronous authoring on the caller
     * @return cancellable unregistered preparation
     */
    public Job<MoleculeSpec> molecule(String slot, String id, Consumer<MoleculeBuilder> configure) {
        synchronized (this) {
            if (closed)
                throw new IllegalStateException("Preparation scope is closed");
        }
        MoleculeBuilder builder = AvogadroApi.builder(id);
        Objects.requireNonNull(configure).accept(builder);
        return start(slot, builder::buildAsync);
    }

    /**
     * Builds one network model in the background using the requested counts, probabilities, and seed. The returned
     * model keeps those values even if you later request a different preview.
     *
     * @param slot replaceable result slot
     * @param definition immutable network recipe
     * @param request immutable counts, chances and seed
     * @return cancellable CPU realization
     */
    public Job<PolymerPreview> network(String slot, PolymerNetworkDefinition definition,
            NetworkPreviewRequest request) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(request);
        return start(slot, () -> MoleculeTasks.async(() -> {
            MoleculeTasks.checkCancelled();
            PolymerPreview preview = definition.preview(request);
            MoleculeTasks.checkCancelled();
            return preview;
        }));
    }

    /**
     * Replaces the prior slot owner and submits preparation through the existing workers.
     *
     * @param slot nonblank replaceable slot
     * @param submit starts the existing worker-backed future
     * @param <T> immutable result type
     * @return owned job
     */
    private <T> Job<T> start(String slot, Supplier<CompletableFuture<T>> submit) {
        Job<?> previous;
        Job<T> job;
        synchronized (this) {
            if (closed)
                throw new IllegalStateException("Preparation scope is closed");
            if (slot == null || slot.isBlank())
                throw new IllegalArgumentException("Preparation slot is required");
            job = new Job<>(slot);
            previous = jobs.put(slot, job);
        }
        // Cancellation can synchronously reenter this scope. Claim first, then recheck.
        if (previous != null)
            previous.close();
        synchronized (this) {
            if (!job.current())
                return job;
        }
        try {
            CompletableFuture<T> work = Objects.requireNonNull(submit.get());
            boolean current;
            synchronized (this) {
                job.work = work;
                current = job.current();
            }
            if (!current) {
                work.cancel(true);
                return job;
            }
            work.whenComplete((value, error) -> {
                boolean owned;
                synchronized (this) {
                    owned = job.current();
                }
                // Never execute completion observers under the ownership monitor.
                if (!owned)
                    job.result.cancel(false);
                else if (error == null)
                    job.result.complete(value);
                else
                    job.result.completeExceptionally(error);
            });
        } catch (Throwable failure) {
            job.result.completeExceptionally(failure);
        }
        return job;
    }

    /**
     * Invalidates every result before requesting cancellation. Cleanup continues even if one job fails.
     */
    @Override
    public void close() {
        List<Job<?>> owned;
        synchronized (this) {
            if (closed)
                return;
            closed = true;
            owned = List.copyOf(jobs.values());
            jobs.clear();
        }
        for (Job<?> job : owned)
            job.close();
    }
    /**
     * One preparation result. Completion is observational; cleanup never claims to undo published data.
     *
     * @param <T> immutable result type
     */
    public final class Job<T> implements AutoCloseable {
        /**
         * Named result or storage slot.
         */
        private final String slot;
        /**
         * Observation-only completion of this operation.
         */
        private final CompletableFuture<T> result = new CompletableFuture<>();
        /**
         * Existing worker-backed future.
         */
        private CompletableFuture<T> work;
        /**
         * One-way callback lifetime guard.
         */
        private boolean disposed;
        /**
         * Retains one named operation and its completion state.
         *
         * @param slot named result or storage slot
         */
        private Job(String slot) {
            this.slot = slot;
        }

        /**
         * Checks this exact owner and its current lifecycle constraints.
         *
         * @return current result
         */
        private boolean current() {
            return !closed && !disposed && jobs.get(slot) == this;
        }

        /**
         * Observes completion without exposing a mutable future.
         *
         * @return observation-only completion stage; cancellation is requested through this handle
         */
        public CompletionStage<T> completion() {
            return result.minimalCompletionStage();
        }

        /**
         * Tests whether this preparation reached a final result.
         *
         * @return whether computation reached any final state
         */
        public boolean done() {
            return result.isDone();
        }

        /**
         * Requests cancellation while the preparation is pending; completed results remain completed.
         *
         * @return true only when a pending result was cancelled; completed results are not rolled back
         */
        public boolean cancel() {
            synchronized (PreparationScope.this) {
                if (result.isDone() || disposed)
                    return false;
            }
            return disposePending();
        }

        /**
         * Delivers once on the supplied executor only if this job remains the slot's current owner.
         *
         * @param executor target thread scheduler (for example, Minecraft's scheduled task bridge)
         * @param callback result or error; exceptions are logged without preventing other cleanup
         * @return this handle for retention
         */
        public Job<T> deliver(Executor executor, BiConsumer<? super T, ? super Throwable> callback) {
            Objects.requireNonNull(executor);
            Objects.requireNonNull(callback);
            result.whenComplete((value, error) -> {
                try {
                    executor.execute(() -> {
                        synchronized (PreparationScope.this) {
                            if (!current())
                                return;
                        }
                        try {
                            callback.accept(value, error);
                        } catch (Throwable rejected) {
                            Avogadro.LOGGER.error("Preparation callback failed", rejected);
                        }
                    });
                } catch (Throwable rejected) {
                    Avogadro.LOGGER.error("Preparation delivery was rejected", rejected);
                }
            });
            return this;
        }

        /**
         * Suppresses any future delivery and interrupts pending CPU work. Repeated calls are harmless.
         */
        @Override
        public void close() {
            disposePending();
        }

        /** Invalidates ownership under the monitor, then reports the actual cancellation outcome outside it. */
        private boolean disposePending() {
            CompletableFuture<T> pending;
            synchronized (PreparationScope.this) {
                if (disposed)
                    return false;
                disposed = true;
                if (jobs.get(slot) == this)
                    jobs.remove(slot);
                pending = work;
            }
            boolean cancelled = result.cancel(false);
            if (pending != null)
                pending.cancel(true);
            return cancelled;
        }
    }
}
