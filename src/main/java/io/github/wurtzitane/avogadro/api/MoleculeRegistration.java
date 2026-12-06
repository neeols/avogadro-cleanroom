package io.github.wurtzitane.avogadro.api;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import io.github.wurtzitane.avogadro.molecule.MoleculeRegistrations;

/**
 * Manages the molecule definitions registered by one mod or pack.
 *
 * <p>
 * Choose a name, usually your mod ID, for the definitions your mod controls. This name is called an owner. Calling
 * clear or replace affects that set; it does not clear another owner's set. Changes made while a server is running are
 * applied on the server thread. The returned future completes when the new view is ready.
 */
public final class MoleculeRegistration {

    /**
     * The owner identifier associated with this registration scope.
     */
    private final String owner;

    /**
     * Indicates whether this registration layer originates from a script.
     */
    private final boolean script;

    /**
     * Creates a {@link MoleculeRegistration} with the specified owner and script flag.
     *
     *
     * @param owner the owner identifier string
     * @param script {@code true} if managed by a script, {@code false} otherwise
     */
    public MoleculeRegistration(String owner, boolean script) {
        this.owner = owner;
        this.script = script;
    }

    /**
     * Returns the name used to group these registrations.
     *
     *
     * @return the owner string
     */
    public String owner() {
        return owner;
    }

    /**
     * Registers a molecule specification under this owner.
     *
     *
     * @param definition the {@link MoleculeSpec} to register
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> register(MoleculeSpec definition) {
        return update(batch -> batch.register(definition));
    }

    /**
     * Builds and registers a molecule definition under this owner.
     *
     *
     * @param definition the {@link MoleculeBuilder} containing the definition
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> register(MoleculeBuilder definition) {
        return register(definition.build());
    }

    /**
     * Removes this name's registration for a molecule ID. A definition supplied by another source may become visible
     * afterward; this method does not ban that molecule ID from every source.
     *
     *
     * @param id the string identifier of the molecule to remove
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> unregister(String id) {
        return update(batch -> batch.remove(id));
    }

    /**
     * Clears all registered definitions and tags under this owner.
     *
     *
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> clear() {
        return replace(new MoleculeBatch());
    }

    /**
     * Changes selected entries in this registration set while keeping entries the callback does not mention. All
     * resulting definitions and tags are checked before the update becomes visible; failure preserves the old set.
     *
     *
     * @param changes a {@link Consumer} modifying the {@link MoleculeBatch}
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> update(Consumer<MoleculeBatch> changes) {
        return MoleculeRegistrations.commit(owner, script, false, changes);
    }

    /**
     * Replaces every molecule and tag registered under this identifier with the supplied batch. Entries omitted from
     * the batch are removed from this set, which can reveal same-ID definitions from another source. Validation failure
     * keeps the previous set. Other registration identifiers are unaffected.
     *
     *
     * @param contents the new {@link MoleculeBatch} containing replacement contents
     * @return a {@link CompletableFuture} resolving to the updated {@link MoleculeView}
     */
    public CompletableFuture<MoleculeView> replace(MoleculeBatch contents) {
        return MoleculeRegistrations.replace(owner, script, contents.data());
    }

    /**
     * Applies the supplied changes and returns a job for checking success or removing the resulting registration set
     * later. Capture the needed input values before this call: the callback runs when the update is applied, on the
     * server thread while a server is active. Releasing an older job cannot remove a newer replacement.
     *
     * @param replace true to discard this owner's previous contents, false to update them
     * @param changes complete draft edits, including definitions and both tag kinds
     * @return publication job; cancellation is accepted only before application starts
     */
    public RegistrationJob submit(boolean replace, Consumer<MoleculeBatch> changes) {
        return MoleculeRegistrations.submitOwned(owner, script, replace, changes);
    }
}
