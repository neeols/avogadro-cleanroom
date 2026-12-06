@file:JvmName("AvogadroKotlin")

package io.github.wurtzitane.avogadro.kotlin

import io.github.wurtzitane.avogadro.api.*
import java.util.concurrent.CompletableFuture

/**
 * Kotlin functions for creating molecule definitions, editing copies, and registering your mod's molecules.
 *
 * Import `io.github.wurtzitane.avogadro.kotlin.*`. All receiver blocks expose the
 * builder methods for atoms, bonds, item/fluid matches, atom details and polymers.
 * A builder collects those choices before creating a definition. Nothing is registered until [register] or [replace].
 * No client classes are referenced here; these functions are safe in common mod code.
 * The host must supply a compatible Kotlin standard library (for example Forgelin).
 */
object Avogadro {
    /**
     * Looks up a definition with explicit Kotlin nullability rather than a Java platform type.
     * Invalid IDs still fail shared validation. The view keeps its current definitions after a reload;
     * request a new view to look up the reloaded data.
     * @receiver retained immutable molecule snapshot
     * @param id namespaced molecule ID
     * @return shared definition, or null when absent
     */
    fun MoleculeView.getOrNull(id: String): io.github.wurtzitane.avogadro.molecule.MoleculeDef? = get(id)

    /**
     * Builds a definition whose values cannot be changed afterward. It is not registered until you submit it.
     * [id] is a stable namespaced ID, such as `mymod:water`; [configure] runs once.
     * Validation and SMILES geometry use the Java builder's rules and exceptions.
     * For expensive geometry, use the builder's `buildAsync()` directly.
     *
     * ```kotlin
     * val water = Avogadro.molecule("mymod:water") {
     *     name("Water")
     *     smiles("O")
     *     fluids("water")
     * }
     * ```
     * @param id stable namespaced molecule identifier
     * @param configure full Java builder receiver, executed once
     * @return immutable unregistered molecule specification
     * @throws IllegalArgumentException if the shared authoring validation rejects the recipe
     */
    fun molecule(id: String, configure: MoleculeBuilder.() -> Unit): MoleculeSpec =
        AvogadroApi.builder(id).apply(configure).build()

    /**
     * Authors a reusable finite fragment. Coordinates are explicit; no chemistry is inferred.
     * Use `addAtom` when you need a returned index, then `attachment` to name it.
     * The returned fragment owns immutable copies of the builder's data.
     * @param configure full fragment builder receiver
     * @return immutable atoms, bonds and named attachments
     */
    fun fragment(configure: StructureBuilder.() -> Unit): StructureFragment =
        StructureBuilder().apply(configure).build()

    /**
     * Builds an assembly recipe, without expanding adjustable parameters.
     * [configure] exposes named parts, groups, repeats, transforms and explicit links.
     * Call the result's `build()` for a finite recipe or pass it to a network definition.
     * @param configure named parts, repeat bodies, authored transforms and links
     * @return assembly recipe; variable counts are resolved when previewing a network
     */
    fun assembly(configure: StructureAssembly.Builder.() -> Unit): StructureAssembly =
        StructureAssembly.builder().apply(configure).build()

    /**
     * Edits a copy of [source] and returns both geometry and original-to-final indices.
     * Each operation addresses current indices; bulk deletion resolves its whole selection first.
     * Removed atoms map to -1. Element changes clear old atom-specific configurations.
     * Materialize a unit cell or template preview before editing topology.
     * @param source finite fragment, left unchanged
     * @param configure operations on current atom indices
     * @return edited fragment and original-to-final index map
     */
    fun edit(source: StructureFragment, configure: StructureEditor.() -> Unit): StructureEditResult =
        StructureEditor(source).apply(configure).build()

    /**
     * Registers [definitions] under [owner], preserving that owner's other entries.
     * The future completes after validation and publication; failures retain the previous view.
     * Do not block a game thread with `join()`; attach `thenAccept`/`whenComplete` instead.
     * Registration scopes belong to your mod ID, not to an individual screen.
     * @param owner your mod's stable registration scope
     * @param definitions immutable models to add or replace within that scope
     * @return publication future, exceptional when the complete update is rejected
     */
    fun register(owner: String, vararg definitions: MoleculeSpec): CompletableFuture<MoleculeView> =
        AvogadroApi.owner(owner).update { batch -> definitions.forEach { batch.register(it) } }

    /**
     * Replaces one owner's entire layer, including tags, with a fresh [configure] batch.
     * Omitted entries are removed only after the whole replacement validates successfully.
     * Build definitions before this call; the block is a commit callback, not a UI callback.
     * Use the Java batch's `register`, `itemTag` and `fluidTag` methods directly.
     * @param owner your mod's registration scope
     * @param configure fresh batch; omitted old entries will be removed
     * @return publication future; validation failure preserves the previous layer
     */
    fun replace(owner: String, configure: MoleculeBatch.() -> Unit): CompletableFuture<MoleculeView> =
        AvogadroApi.owner(owner).replace(MoleculeBatch().apply(configure))
    /**
     * Authors expensive geometry on the shared worker pool after capturing this builder's data.
     * Attach a completion handler; never block a game thread waiting for work scheduled to it.
     * @param id stable namespaced molecule identifier
     * @param configure full Java builder receiver, run now on the caller's thread
     * @return future of the immutable unregistered specification
     */
    fun moleculeAsync(id: String, configure: MoleculeBuilder.() -> Unit): CompletableFuture<MoleculeSpec> =
        AvogadroApi.builder(id).apply(configure).buildAsync()
    /** Creates an explicit CPU preparation owner. Keep it until teardown; results require an explicit delivery executor.
     * @return empty cancellable preparation scope, shared with the Java lifecycle engine
     */
    fun preparation(): io.github.wurtzitane.avogadro.api.PreparationScope = io.github.wurtzitane.avogadro.api.PreparationScope()

}
