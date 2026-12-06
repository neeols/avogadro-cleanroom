package io.github.wurtzitane.avogadro.scala

import io.github.wurtzitane.avogadro.api.*
import java.util.concurrent.CompletableFuture
import scala.concurrent.Future
import scala.jdk.FutureConverters.*
import scala.jdk.CollectionConverters.*
import io.github.wurtzitane.avogadro.molecule.MoleculeDef

/** Scala 3 functions for creating molecules, editing copies, and registering your mod's definitions.
  *
  * Import `io.github.wurtzitane.avogadro.scala.Avogadro`. Each block receives the
  * builder, an object on which you choose atoms, bonds, matches and inspection details
  * before creating a definition. No registration happens while building it. Common-side code can use
  * this object without loading the client. The host supplies Scala 3 through Scalar;
  * Scalar Legacy's Scala 2.11 runtime cannot execute these helpers.
  *
  * {{{
  * val water = Avogadro.molecule("mymod:water") { m =>
  *   m.name("Water").smiles("O").fluids("water")
  * }
  * Avogadro.register("mymod", water)
  * }}}
  */
object Avogadro:
  /** Builds an immutable specification with a stable namespaced identifier.
    *
    * @param id saved identifier, such as `mymod:water`
    * @param configure runs once against the full Java molecule builder
    * @return validated specification; no owner or global state changes
    * @throws java.lang.IllegalArgumentException when Java authoring validation fails
    * @note For expensive SMILES work use the Java builder's `buildAsync()` instead.
    */
  def molecule(id: String)(configure: MoleculeBuilder => Unit): MoleculeSpec =
    val builder = AvogadroApi.builder(id)
    configure(builder)
    builder.build()

  /** Builds a reusable fragment with explicit coordinates and connectivity.
    *
    * @param configure add atoms, bonds, named attachments and atomic overrides
    * @return immutable fragment; indices follow insertion order starting at zero
    * @note `addAtom` returns an index; `atom` returns the builder for chaining.
    */
  def fragment(configure: StructureBuilder => Unit): StructureFragment =
    val builder = new StructureBuilder()
    configure(builder)
    builder.build()

  /** Authors an assembly recipe without expanding variable counts.
    *
    * @param configure named parts, nested repeats, explicit links and authored transforms
    * @return shared Java assembly, usable for finite geometry or adjustable networks
    * @note No bond inference, reaction simulation or valence repair is performed.
    */
  def assembly(configure: StructureAssembly.Builder => Unit): StructureAssembly =
    val builder = StructureAssembly.builder()
    configure(builder)
    builder.build()

  /** Edits a copy and returns the resulting fragment with its index map.
    *
    * @param source finite fragment; materialize a unit cell or preview before topology edits
    * @param configure operations use current indices; bulk deletion resolves its selection first
    * @return geometry plus original-to-final map; removed atoms map to -1
    * @note Element changes clear old atom-specific configurations. The source stays immutable.
    */
  def edit(source: StructureFragment)(configure: StructureEditor => Unit): StructureEditResult =
    val editor = new StructureEditor(source)
    configure(editor)
    editor.build()

  /** Registers definitions while retaining the owner's other entries and tags.
    *
    * @param owner your mod ID; reuse one stable owner for related registrations
    * @param definitions immutable authored specifications
    * @return future completed after validation and publication, exceptionally on failure
    * @note Never block a game thread waiting for this future. Use `whenComplete` for errors.
    */
  def register(owner: String, definitions: MoleculeSpec*): CompletableFuture[MoleculeView] =
    AvogadroApi.owner(owner).update(batch => definitions.foreach(d => batch.register(d)))

  /** Replaces the owner's complete layer atomically, including tags.
    *
    * @param owner your mod ID; no other owner's contributions are changed
    * @param configure fill a fresh batch with `register`, `itemTag` and `fluidTag`
    * @return publication future; a rejected replacement preserves the previous layer
    * @note Omitted entries are removed. Prepare expensive definitions before entering this block.
    */
  def replace(owner: String)(configure: MoleculeBatch => Unit): CompletableFuture[MoleculeView] =
    val batch = new MoleculeBatch()
    configure(batch)
    AvogadroApi.owner(owner).replace(batch)

  /** Builds expensive geometry through the existing asynchronous Java authoring engine.
    * @param id stable namespaced molecule identifier
    * @param configure full builder, configured synchronously before asynchronous parsing
    * @return future of the immutable unregistered definition; handle failures without blocking game threads
    */
  def moleculeAsync(id: String)(configure: MoleculeBuilder => Unit): CompletableFuture[MoleculeSpec] =
    val builder = AvogadroApi.builder(id)
    configure(builder)
    builder.buildAsync()

  /** Creates a CPU preparation owner. Close it at teardown; delivery uses the executor supplied by the caller.
    * @return empty cancellable scope with no coroutine or effect-library requirement
    */
  def preparation(): io.github.wurtzitane.avogadro.api.PreparationScope =
    new io.github.wurtzitane.avogadro.api.PreparationScope()

  /** Registers through the shared owner API and observes publication as a Scala Future.
    * @param owner stable mod owner
    * @param definitions immutable definitions to publish
    * @return observation of the same commit; failure retains the previous view
    * @note Submission runs now. Callbacks use their caller-supplied ExecutionContext, not a game executor.
    *       This Future has no cancellation or release operation; retain a RegistrationJob when those are needed.
    */
  def registerFuture(owner: String, definitions: MoleculeSpec*): Future[MoleculeView] =
    register(owner, definitions*).asScala

  /** Replaces one complete layer and observes the shared publication without blocking.
    * @param owner stable mod owner
    * @param configure synchronous authoring block; omitted old entries are removed on success
    * @return Scala observation of publication; authoring exceptions still throw synchronously
    * @note Does not create an executor, cancel a job, or automatically release the layer.
    */
  def replaceFuture(owner: String)(configure: MoleculeBatch => Unit): Future[MoleculeView] =
    replace(owner)(configure).asScala

  /** Observes shared asynchronous geometry authoring as a Scala Future.
    * @param id stable molecule identifier
    * @param configure builder block executed now on the calling thread
    * @return unregistered definition; asynchronous failures fail the Future
    * @note Uses the existing preparation workers; never Await on a game thread.
    */
  def moleculeFuture(id: String)(configure: MoleculeBuilder => Unit): Future[MoleculeSpec] =
    moleculeAsync(id)(configure).asScala

  /** Scala lookup and collection conveniences over a retained immutable Java snapshot. */
  extension (view: MoleculeView)
    /** Looks up an ID without exposing null. Invalid IDs still use the Java validator.
      * @param id molecule ID
      * @return existing shared definition, or None
      */
    def getOption(id: String): Option[MoleculeDef] = Option(view.get(id))

    /** Copies the snapshot's sorted definition list into an immutable Scala Vector.
      * @return shared definition objects in ID order; later reloads do not change this Vector
      */
    def definitionsVector: Vector[MoleculeDef] = view.sortedDefinitions().asScala.toVector

  /** Observation conveniences which leave explicit job ownership with the caller. */
  extension (job: RegistrationJob)
    /** Observes this job without changing cancellation, publication, or release behavior.
      * @return read-only Scala completion; schedule UI callbacks explicitly
      */
    def completionFuture: Future[MoleculeView] =
      // Scala's converter inspects CompletableFuture.isDone, which JDK MinimalStage rejects.
      // Its public copy is observation-only with respect to the actual registration job.
      job.completion().toCompletableFuture().asScala
