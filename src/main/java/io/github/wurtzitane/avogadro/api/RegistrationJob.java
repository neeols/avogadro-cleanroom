package io.github.wurtzitane.avogadro.api;

import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * Tracks one molecule registration update and lets its caller remove the set installed by that update later.
 *
 * <p>
 * Keep the job returned by {@link MoleculeRegistration#submit(boolean, java.util.function.Consumer)} to check progress,
 * observe success or failure, or request cleanup when your feature is disabled. Cancellation can prevent queued work;
 * it cannot interrupt changes that are already being applied or undo a successful update.
 *
 * <p>
 * After success, the job retains the exact view produced by its update. Releasing it removes the resulting complete
 * registration set only if that same set is still current. An old job cannot remove a newer replacement. Observe the
 * separate release result as cleanup can be rejected when other definitions still depend on this set.
 */
public interface RegistrationJob extends AutoCloseable {
    /**
     * Publication states. Release has its own completion stage, not a fabricated rollback state.
     */
    enum State {
        /**
         * Publication is queued and may still be cancelled.
         */
        PENDING,
        /**
         * Atomic application started; cancellation is no longer accepted.
         */
        APPLYING,
        /**
         * The complete validated contribution was published.
         */
        SUCCEEDED,
        /**
         * Publication was rejected; the prior snapshot remains available.
         */
        FAILED,
        /**
         * Queued publication was prevented.
         */
        CANCELLED
    }
    /**
     * Reports the current publication state independently of later cleanup.
     *
     * @return current publication state
     */
    State state();

    /**
     * Returns the successful immutable publication snapshot retained by this job.
     *
     * @return immutable successful publication snapshot, or null before success
     */
    MoleculeView view();

    /**
     * Returns the publication error without discarding it after completion.
     *
     * @return publication failure, or null when none
     */
    Throwable failure();

    /**
     * Observes completion without exposing a mutable future.
     *
     * @return observation-only completion stage
     */
    CompletionStage<MoleculeView> completion();

    /**
     * Prevents queued publication while the job is still pending.
     *
     * @return true only if queued publication was prevented
     */
    boolean cancel();

    /**
     * Registers one observer, including after completion. Each registration runs once; listener errors cannot change
     * publication outcome. It runs on the completing thread, or the registering thread if late. Client UI work must be
     * scheduled onto the client thread explicitly.
     *
     * @param listener outcome observer
     */
    void onComplete(Consumer<RegistrationJob> listener);

    /**
     * Releases the resulting owner layer only while this exact generation is still current. Cancels pending work first.
     * A release after supersession is a successful no-op. A rejected release leaves the layer valid and may be retried
     * after its dependencies change.
     *
     * @return asynchronous cleanup result; observe failures without blocking a game thread
     */
    CompletionStage<MoleculeView> release();

    /**
     * Tests whether ownership-specific cleanup completed successfully.
     *
     * @return whether a release completed successfully, including a superseded no-op
     */
    boolean released();

    /**
     * Requests asynchronous release and logs failure; use release() to observe cleanup directly.
     */
    @Override
    void close();
}
