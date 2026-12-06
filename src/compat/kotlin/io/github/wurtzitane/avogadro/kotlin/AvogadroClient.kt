package io.github.wurtzitane.avogadro.kotlin

import io.github.wurtzitane.avogadro.api.client.*
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure

/**
 * Client-only Kotlin presentation helpers. Keep imports and calls in your client proxy or screen.
 * They share the Java renderer, viewport clipping, export validation and job engine.
 * They never create another definition or alter stored geometry.
 */
object AvogadroClient {
    /**
     * Draws [structure] in a rectangular viewport on the render thread.
     * [elapsedSeconds] is caller-owned animation time; reuse it for reproducible rotation.
     * [options] affects only this draw, so simultaneous screens can use independent styles.
     * Use `MoleculeRenderOptions.builder()` for palettes, camera, sizes and background.
     * @param structure existing shared atom/bond geometry
     * @param x viewport left edge in GUI pixels
     * @param y viewport top edge in GUI pixels
     * @param width viewport width
     * @param height viewport height
     * @param options camera and style for this draw only
     * @param elapsedSeconds seconds since your animation began
     */
    fun render(structure: MoleculeStructure, x: Int, y: Int, width: Int, height: Int,
               options: MoleculeRenderOptions = MoleculeRenderOptions.builder().build(), elapsedSeconds: Double = 0.0) {
        AvogadroClientApi.render(structure, x, y, width, height, options, elapsedSeconds)
    }

    /**
     * Finishes and submits an existing typed request builder on the client thread.
     * Start with `MediaExportRequest.molecule`, `molecules`, `item`, `atom` or `polymer`.
     * [configure] exposes export size, GIF/MP4 options, render style and exact realization metadata.
     * Returns the engine's job-specific progress, cancellation and completion handle.
     * A busy engine rejects the request; this helper does not queue or retry it.
     * Completion listeners run once on the client thread after cleanup, including late listeners.
     * @param request typed request from the shared Java request factories
     * @param configure client-thread request builder receiver
     * @return retained progress, cancellation and terminal-result handle
     * @throws java.io.IOException if output preparation or encoder setup fails
     * @throws IllegalStateException when the shared engine rejects submission
     */
    fun exportMedia(request: MediaExportRequest.Builder,
               configure: MediaExportRequest.Builder.() -> Unit): ExportJob =
        AvogadroClientApi.exports().submit(request.apply(configure).build())
}
