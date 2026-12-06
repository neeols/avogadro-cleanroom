package io.github.wurtzitane.avogadro.api.client;

/**
 * Tracks one export so you can show progress, request cancellation, and check whether its file was saved. The final
 * result remains available on this object even after another export starts.
 */
public interface ExportJob extends MediaExportJob {
}
