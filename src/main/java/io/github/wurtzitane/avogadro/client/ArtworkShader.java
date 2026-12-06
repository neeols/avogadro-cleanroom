package io.github.wurtzitane.avogadro.client;

import java.util.LinkedHashMap;
import java.util.Map;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Marks only the current flat-artwork draws for optional shader corrections. Ordinary entities retain the pack's
 * original behavior. Uniform values belong to linked programs and are restored even when drawing fails; locations are
 * queried rather than retained across shader reloads, which may recycle program names.
 */
final class ArtworkShader implements AutoCloseable {
    static final String UNIFORM = "avogadroArtworkSurface";
    private static final ThreadLocal<ArtworkShader> CURRENT = new ThreadLocal<>();
    private final Thread owner = Thread.currentThread();
    private final ArtworkShader previous = CURRENT.get();
    private final Map<Integer, int[]> uniforms = new LinkedHashMap<>();
    private final int surface;
    private boolean closed;

    private ArtworkShader(boolean wall) {
        surface = wall ? 1 : 2;
        CURRENT.set(this);
    }

    /** Opens a client-render-thread scope; each selected surface program is marked immediately before drawing. */
    static ArtworkShader open() {
        return open(true);
    }

    /** Items retain their physical shadow position; wall artwork receives shadows on its support plane. */
    static ArtworkShader open(boolean wall) {
        return new ArtworkShader(wall);
    }

    /** Applies the marker after the optional world pipeline has selected its textured or untextured program. */
    static void apply() {
        ArtworkShader current = CURRENT.get();
        if (current == null)
            return;
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (program == 0 || current.uniforms.containsKey(program))
            return;
        int location = GL20.glGetUniformLocation(program, UNIFORM);
        if (location < 0)
            return;
        int value = GL20.glGetUniformi(program, location);
        current.uniforms.put(program, new int[]{location, value});
        GL20.glUniform1i(location, current.surface);
    }

    /** Restores every touched program and the enclosing scope, without changing the selected draw program. */
    @Override
    public void close() {
        if (closed)
            return;
        if (Thread.currentThread() != owner || CURRENT.get() != this)
            throw new IllegalStateException("Artwork scopes must close in order on their opening thread");
        closed = true;
        int program = uniforms.isEmpty() ? 0 : GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        try {
            for (var entry : uniforms.entrySet()) {
                GL20.glUseProgram(entry.getKey());
                GL20.glUniform1i(entry.getValue()[0], entry.getValue()[1]);
            }
        } finally {
            if (!uniforms.isEmpty())
                GL20.glUseProgram(program);
            if (previous == null)
                CURRENT.remove();
            else
                CURRENT.set(previous);
        }
    }
}
