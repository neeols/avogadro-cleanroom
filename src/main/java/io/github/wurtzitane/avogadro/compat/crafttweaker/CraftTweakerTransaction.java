package io.github.wurtzitane.avogadro.compat.crafttweaker;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import io.github.wurtzitane.avogadro.api.*;
import io.github.wurtzitane.avogadro.molecule.MoleculeRegistrations;

import crafttweaker.CraftTweakerAPI;
import crafttweaker.IAction;
import crafttweaker.annotations.ZenRegister;
import stanhebben.zenscript.annotations.*;

/**
 * Collects molecule and tag changes in ZenScript and applies them together when commit is called.
 *
 * <p>
 * Use a named transaction when related changes must all succeed or all be rejected. Committing consumes this draft;
 * start another draft for the next update. The returned job reports completion and controls cleanup for the set it
 * installed. Other registration sets are unaffected.
 */
@ZenRegister
@ZenClass("mods.avogadro.Transaction")
public final class CraftTweakerTransaction {
    /**
     * Exact owner of this contribution.
     */
    private final String owner;
    /**
     * Immutable-capture operations applied to a private draft.
     */
    private final List<Consumer<MoleculeBatch>> changes = new ArrayList<>();
    /**
     * Prevents mutation after ownership transfer.
     */
    private boolean replacement, sealed;

    /**
     * Uses a dedicated script scope instead of taking ownership of legacy CraftTweaker declarations.
     *
     * @param owner stable lowercase script owner name, without the reserved crafttweaker prefix
     */
    public CraftTweakerTransaction(String owner) {
        this.owner = "crafttweaker." + Objects.requireNonNull(owner);
        MoleculeRegistrations.owner(this.owner, true);
    }

    /**
     * Rejects mutation after the draft has been submitted.
     */
    private void check() {
        if (sealed)
            throw new IllegalStateException("Transaction was already submitted");
    }

    /**
     * Starts from an empty owner layer instead of retaining omitted old entries.
     *
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction replaceAll() {
        check();
        replacement = true;
        return this;
    }

    /**
     * Captures a detached immutable molecule before queuing the transaction.
     *
     * @param definition full fluent definition
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction register(CraftTweakerMolecules.Definition definition) {
        check();
        MoleculeSpec snapshot = definition.snapshot();
        changes.add(batch -> batch.register(snapshot));
        return this;
    }

    /**
     * Parses and stages a detached JSON definition in this transaction.
     *
     * @param id molecule ID
     * @param json complete public recipe
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction registerJson(String id, String json) {
        check();
        MoleculeSpec snapshot = MoleculeSpec.fromJson(id, json);
        changes.add(batch -> batch.register(snapshot));
        return this;
    }

    /**
     * Stages removal from this transaction’s owner layer.
     *
     * @param id molecule ID removed only from this owner
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction remove(String id) {
        check();
        var key = new net.minecraft.util.ResourceLocation(id);
        changes.add(batch -> batch.remove(key));
        return this;
    }

    /**
     * Stages an item tag with copied selectors alongside the definitions.
     *
     * @param id tag ID
     * @param replace lower-layer replacement flag
     * @param selectors detached selectors
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction itemTag(String id, boolean replace, String[] selectors) {
        check();
        String[] snapshot = selectors.clone();
        changes.add(batch -> batch.itemTag(id, replace, snapshot));
        return this;
    }

    /**
     * Stages a fluid tag with copied selectors alongside the definitions.
     *
     * @param id tag ID
     * @param replace lower-layer replacement flag
     * @param selectors detached selectors
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction fluidTag(String id, boolean replace, String[] selectors) {
        check();
        String[] snapshot = selectors.clone();
        changes.add(batch -> batch.fluidTag(id, replace, snapshot));
        return this;
    }

    /**
     * Stages removal of an item tag from this owner layer.
     *
     * @param id owner-local item tag ID
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction removeItemTag(String id) {
        check();
        changes.add(batch -> batch.removeItemTag(id));
        return this;
    }

    /**
     * Stages removal of a fluid tag from this owner layer.
     *
     * @param id owner-local fluid tag ID
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerTransaction removeFluidTag(String id) {
        check();
        changes.add(batch -> batch.removeFluidTag(id));
        return this;
    }

    /**
     * Queues a logged transaction with frozen operations. Application and cleanup retain the real registry's authority.
     *
     * @return observable publication and cleanup handle
     */
    @ZenMethod
    public Job commit() {
        check();
        sealed = true;
        List<Consumer<MoleculeBatch>> operations = List.copyOf(changes);
        boolean replace = replacement;
        Job result = new Job();
        try {
            CraftTweakerAPI.apply(new IAction() {
                @Override
                public String describe() {
                    return "Apply Avogadro transaction for " + owner;
                }

                @Override
                public void apply() {
                    result.activate(() -> MoleculeRegistrations.owner(owner, true).submit(replace,
                            batch -> operations.forEach(change -> change.accept(batch))));
                }
            });
        } catch (Throwable failure) {
            result.fail(failure);
            throw failure;
        }
        return result;
    }
    /**
     * Completion observers run on the common publication thread, never implicitly on the client render thread.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.RegistrationCompletion")
    @FunctionalInterface
    public interface Completion {
        /**
         * Receives one final publication result on the common publication thread.
         *
         * @param job completed job, including failure or cancellation
         */
        @ZenMethod
        void complete(Job job);
    }

    /**
     * Result of one logged transaction, including cancellation before the action dispatcher applies it.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.RegistrationJob")
    public static final class Job implements AutoCloseable {
        /**
         * Retained phase data used by its enclosing owner.
         */
        private enum Phase {
            /**
             * W a i t i n g.
             */
            WAITING,
            /**
             * A c t i v a t i n g.
             */
            ACTIVATING,
            /**
             * B o u n d.
             */
            BOUND,
            /**
             * Queued publication was prevented.
             */
            CANCELLED,
            /**
             * Publication was rejected; the prior snapshot remains available.
             */
            FAILED
        }
        /**
         * Atomic publication lifecycle state.
         */
        private final AtomicReference<Phase> phase = new AtomicReference<>(Phase.WAITING);
        /**
         * Done.
         */
        private final CompletableFuture<Job> done = new CompletableFuture<>();
        /**
         * Native job.
         */
        private volatile RegistrationJob nativeJob;
        /**
         * Activation failure.
         */
        private volatile Throwable activationFailure;
        /**
         * Close requested.
         */
        private volatile boolean closeRequested;
        /**
         * Creates a pending script-visible handle.
         */
        private Job() {}

        /**
         * Binds the shared receipt before delivering any user completion callback.
         *
         * @param submission common registry submission
         */
        private void activate(java.util.function.Supplier<RegistrationJob> submission) {
            if (!phase.compareAndSet(Phase.WAITING, Phase.ACTIVATING))
                return;
            try {
                nativeJob = submission.get();
                phase.set(Phase.BOUND);
                nativeJob.onComplete(ignored -> done.complete(this));
                if (closeRequested)
                    nativeJob.close();
            } catch (Throwable rejected) {
                fail(rejected);
            }
        }

        /**
         * Retains a failure that occurred before a common registration job could be installed.
         *
         * @param failure failure before a shared registry job could be bound
         */
        private void fail(Throwable failure) {
            activationFailure = failure;
            phase.set(Phase.FAILED);
            done.complete(this);
        }

        /**
         * Reports whether publication is pending, applying, succeeded, failed or cancelled.
         *
         * @return pending, applying, succeeded, failed or cancelled
         */
        @ZenGetter("state")
        public String state() {
            if (phase.get() == Phase.CANCELLED)
                return "cancelled";
            if (phase.get() == Phase.FAILED)
                return "failed";
            RegistrationJob job = nativeJob;
            return job == null ? "pending" : job.state().name().toLowerCase(java.util.Locale.ROOT);
        }

        /**
         * Returns the retained publication failure as script-readable text.
         *
         * @return publication/activation failure, or empty text
         */
        @ZenGetter("failure")
        public String failure() {
            Throwable failure = activationFailure;
            if (failure == null && nativeJob != null)
                failure = nativeJob.failure();
            return failure == null ? "" : failure.toString();
        }

        /**
         * Returns the revision produced by successful publication, or -1 before success.
         *
         * @return successful snapshot revision, or -1
         */
        @ZenGetter("revision")
        public long revision() {
            return nativeJob == null || nativeJob.view() == null ? -1 : nativeJob.view().revision();
        }

        /**
         * Tests whether this exact contribution has completed its cleanup request.
         *
         * @return whether the contribution was released or prevented from applying
         */
        @ZenGetter("released")
        public boolean released() {
            return phase.get() == Phase.CANCELLED || nativeJob != null && nativeJob.released();
        }

        /**
         * Requests cancellation before atomic application starts; it never rolls back a successful publication.
         *
         * @return true only when application was actually prevented
         */
        @ZenMethod
        public boolean cancel() {
            if (phase.compareAndSet(Phase.WAITING, Phase.CANCELLED)) {
                done.complete(this);
                return true;
            }
            RegistrationJob job = nativeJob;
            return phase.get() == Phase.BOUND && job != null && job.cancel();
        }

        /**
         * Retains an exactly-once observer. Its exception is logged without changing the outcome or other observers.
         *
         * @param listener common-side outcome callback
         */
        @ZenMethod
        public void onComplete(Completion listener) {
            Objects.requireNonNull(listener);
            done.thenAccept(job -> {
                try {
                    listener.complete(job);
                } catch (Throwable failure) {
                    CraftTweakerAPI.logError("Avogadro registration listener failed: " + failure);
                }
            });
        }

        /**
         * Cancels queued work or releases only this still-current owner generation.
         */
        @Override
        @ZenMethod
        public void close() {
            closeRequested = true;
            if (cancel())
                return;
            RegistrationJob job = nativeJob;
            if (job != null)
                job.close();
        }
    }
}
