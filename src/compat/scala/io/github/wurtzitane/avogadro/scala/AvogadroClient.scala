package io.github.wurtzitane.avogadro.scala

import io.github.wurtzitane.avogadro.api.client.*
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure

/** Client-only Scala presentation tools sharing Avogadro's renderer and export engine.
  * Keep this import in client proxies and screens. Never reference it from a
  * dedicated-server entry point. Camera, styling and time do not alter chemistry.
  */
object AvogadroClient:
  /** Draws a rectangular viewport from the client render thread.
    *
    * @param structure the existing shared geometry
    * @param x left edge in GUI pixels
    * @param y top edge in GUI pixels
    * @param width viewport width in GUI pixels
    * @param height viewport height in GUI pixels
    * @param options independent camera, palette and style for this draw
    * @param elapsedSeconds caller-owned animation time; equal times give equal rotations
    */
  def render(structure: MoleculeStructure, x: Int, y: Int, width: Int, height: Int,
             options: MoleculeRenderOptions = MoleculeRenderOptions.builder().build(),
             elapsedSeconds: Double = 0.0): Unit =
    AvogadroClientApi.render(structure, x, y, width, height, options, elapsedSeconds)

  /** Completes a typed request and submits it on the client thread.
    *
    * @param request start with `MediaExportRequest.molecule`, `molecules`, `item`, `atom` or `polymer`
    * @param configure set export options, rendering style and realization metadata on the shared builder
    * @return job-specific progress, cancellation and retained terminal result
    * @throws java.lang.IllegalStateException if another export is active or submission is on the wrong thread
    * @note No queue or retry is added. Completion listeners run exactly once on the client
    * thread after cleanup; late listeners receive the retained result. Listener errors cannot
    * change the export outcome. The job never cancels a later export.
    */
  def exportMedia(request: MediaExportRequest.Builder)(configure: MediaExportRequest.Builder => Unit): ExportJob =
    configure(request)
    AvogadroClientApi.exports().submit(request.build())
