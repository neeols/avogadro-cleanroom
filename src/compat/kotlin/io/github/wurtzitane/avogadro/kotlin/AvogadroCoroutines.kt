package io.github.wurtzitane.avogadro.kotlin

import io.github.wurtzitane.avogadro.api.*
import java.util.concurrent.CompletionStage
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Optional coroutine helpers. Only callers of this object need kotlinx-coroutines-core.
 * The normal Kotlin facade and Java/Scala consumers do not load this class.
 *
 * Cancellation stops waiting; it does not cancel preparation, undo publication, or release an owner.
 * Keep a [RegistrationJob] and call its explicit cancel/release methods when managing its lifetime.
 * Continuations resume through their coroutine context; this object never chooses a game dispatcher.
 */
object AvogadroCoroutines {
    /**
     * Observes a stage without transferring ownership of the underlying operation.
     * Completion may arrive on any thread; the coroutine context controls dispatched resumption.
     * @receiver existing operation, never cancelled by this wait
     * @return successful result; failure is rethrown through the coroutine
     */
    suspend fun <T> CompletionStage<T>.awaitCompletion(): T = suspendCancellableCoroutine { continuation ->
        whenComplete { value, error ->
            continuation.resumeWith(if (error == null) Result.success(value) else Result.failure(error))
        }
    }

    /**
     * Publishes definitions using the existing owner update and suspends until completion.
     * @param owner stable mod owner
     * @param definitions already-authored immutable definitions
     * @return published snapshot; cancellation of this wait leaves publication running
     */
    suspend fun registerAwait(owner: String, vararg definitions: MoleculeSpec): MoleculeView =
        Avogadro.register(owner, *definitions).awaitCompletion()

    /**
     * Replaces a complete owner layer; authoring runs synchronously before waiting.
     * @param owner stable mod owner
     * @param configure fresh batch; omitted entries are removed on successful publication
     * @return published snapshot; failures preserve the previous layer
     */
    suspend fun replaceAwait(owner: String, configure: MoleculeBatch.() -> Unit): MoleculeView =
        Avogadro.replace(owner, configure).awaitCompletion()

    /**
     * Authors geometry on the existing workers, then resumes with an unregistered definition.
     * @param id stable molecule identifier
     * @param configure builder block run immediately on the caller's thread
     * @return authored definition; cancelling the wait does not interrupt the shared workers
     */
    suspend fun moleculeAwait(id: String, configure: MoleculeBuilder.() -> Unit): MoleculeSpec =
        Avogadro.moleculeAsync(id, configure).awaitCompletion()
}
