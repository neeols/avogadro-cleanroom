package io.github.wurtzitane.avogadro.client;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.WeakHashMap;

import io.github.wurtzitane.avogadro.Config;

import org.lwjgl.opengl.*;

/** A context-owned multisample color/depth target; resolving preserves the requested pixel dimensions. */
public final class MultisampleTarget implements AutoCloseable {
    /** Per-target allocation ceiling, including color and depth samples. */
    private static final long MAX_BYTES = 256L * 1024 * 1024;
    /** Pools are independent for main and detached-window contexts. */
    private static final WeakHashMap<GLCapabilities, LinkedHashMap<String, MultisampleTarget>> POOLS = new WeakHashMap<>();
    /** The graphics context in which these native names are valid. */
    private final WeakReference<GLCapabilities> owner = new WeakReference<>(GL.getCapabilities());
    /** Target dimensions and effective sample count, frozen for an export. */
    private final int width, height, samples;
    /** Owned framebuffer and renderbuffers. Zero indicates unsupported/disabled antialiasing. */
    private int framebuffer, color, depth;

    /**
     * Allocates a bounded target, or leaves it disabled when multisampling is unavailable.
     *
     * @param width output width in pixels
     * @param height output height in pixels
     */
    public MultisampleTarget(int width, int height) {
        this(width, height, Config.PREVIEW_ANTIALIASING.get(), Config.PREVIEW_SAMPLES.get());
    }

    /**
     * Allocates a target with settings captured when its export was created.
     *
     * @param width output width in pixels
     * @param height output height in pixels
     * @param enabled whether the capture requests antialiasing
     * @param requestedSamples requested sample count; reduced to hardware and storage limits
     */
    public MultisampleTarget(int width, int height, boolean enabled, int requestedSamples) {
        this.width = width;
        this.height = height;
        int requested = enabled && GL.getCapabilities().OpenGL30
                ? Math.min(8, Math.min(requestedSamples, GL11.glGetInteger(GL30.GL_MAX_SAMPLES)))
                : 0;
        int selected = requested >= 8 ? 8 : requested >= 4 ? 4 : requested >= 2 ? 2 : 0;
        while (selected >= 2 && (long) width * height * selected * 8 > MAX_BYTES)
            selected /= 2;
        samples = selected >= 2 ? selected : 0;
        if (samples == 0 || width <= 0 || height <= 0)
            return;
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int renderbuffer = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        try {
            framebuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            color = attachment(GL30.GL_COLOR_ATTACHMENT0, GL11.GL_RGBA8);
            depth = attachment(GL30.GL_DEPTH_ATTACHMENT, GL14.GL_DEPTH_COMPONENT24);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete multisample target");
        } catch (RuntimeException failure) {
            close();
            io.github.wurtzitane.avogadro.Avogadro.LOGGER.warn("Preview antialiasing unavailable: {}",
                    failure.getMessage());
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, renderbuffer);
        }
    }

    /** Allocates and attaches one renderbuffer, releasing it if attachment fails. */
    private int attachment(int point, int format) {
        int buffer = GL30.glGenRenderbuffers();
        try {
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, buffer);
            GL30.glRenderbufferStorageMultisample(GL30.GL_RENDERBUFFER, samples, format, width, height);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, point, GL30.GL_RENDERBUFFER, buffer);
            return buffer;
        } catch (RuntimeException | Error failure) {
            GL30.glDeleteRenderbuffers(buffer);
            throw failure;
        }
    }

    /**
     * Returns the target used for drawing.
     *
     * @return native framebuffer name, or zero when antialiasing is disabled or unsupported
     */
    public int framebuffer() {
        return framebuffer;
    }

    /**
     * Combines samples into an equally sized ordinary framebuffer. The caller restores bindings.
     *
     * @param destination framebuffer receiving the resolved color
     */
    public void resolve(int destination) {
        if (framebuffer == 0)
            return;
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }

    /** Releases native names only in the owning context; repeated calls are harmless. */
    @Override
    public void close() {
        if (owner.get() == GL.getCapabilities()) {
            if (framebuffer != 0)
                GL30.glDeleteFramebuffers(framebuffer);
            if (color != 0)
                GL30.glDeleteRenderbuffers(color);
            if (depth != 0)
                GL30.glDeleteRenderbuffers(depth);
        }
        framebuffer = color = depth = 0;
    }

    /** Deletes pooled targets belonging to the current context during resource cleanup. */
    static void clearPool() {
        var pool = POOLS.remove(GL.getCapabilities());
        if (pool != null)
            pool.values().forEach(MultisampleTarget::close);
    }

    /**
     * Copies the current clipped backdrop, then redirects only the model pass into a reusable target.
     *
     * @return a scope that resolves its color and restores framebuffer, viewport, scissor, and sample state
     */
    static Scope openClip() {
        if (!Config.PREVIEW_ANTIALIASING.get() || !GL.getCapabilities().OpenGL30)
            return new Scope(null);
        // A surrounding media target already provides multisampling across incremental draw ranges.
        if (GL11.glGetInteger(GL13.GL_SAMPLES) > 0)
            return new Scope(null);
        int[] box = new int[4];
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
        if (box[2] <= 0 || box[3] <= 0 || Math.max(box[2], box[3]) < 96)
            return new Scope(null);
        var pool = POOLS.computeIfAbsent(GL.getCapabilities(), ignored -> new LinkedHashMap<>(4, .75f, true));
        String key = box[2] + ":" + box[3] + ":" + Config.PREVIEW_SAMPLES.get();
        MultisampleTarget target = pool.get(key);
        if (target == null) {
            // One retained target bounds storage when previews of different sizes alternate.
            pool.values().forEach(MultisampleTarget::close);
            pool.clear();
            target = new MultisampleTarget(box[2], box[3]);
            pool.put(key, target);
        }
        return new Scope(target.framebuffer == 0 ? null : target);
    }

    /** Restores the caller's graphics state on ordinary, exceptional, and early-return paths. */
    static final class Scope implements AutoCloseable {
        private final MultisampleTarget target;
        private int draw, read, drawBuffer, readBuffer;
        private final int[] box = new int[4], viewport = new int[4];
        private boolean closed;

        /** Begins a clipped model pass; a null target is a no-op scope. */
        private Scope(MultisampleTarget target) {
            this.target = target;
            if (target == null)
                return;
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            drawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
            readBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
            GL11.glReadBuffer(drawBuffer);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.framebuffer);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL30.glBlitFramebuffer(box[0], box[1], box[0] + box[2], box[1] + box[3], 0, 0, box[2], box[3],
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target.framebuffer);
            GL11.glViewport(viewport[0] - box[0], viewport[1] - box[1], viewport[2], viewport[3]);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(0, 0, box[2], box[3]);
            GL11.glEnable(GL13.GL_MULTISAMPLE);
        }

        /** Resolves only the clipped rectangle; unrelated UI/world pixels and depth stay outside this target. */
        @Override
        public void close() {
            if (closed || target == null)
                return;
            closed = true;
            try {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.framebuffer);
                GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
                GL11.glDrawBuffer(drawBuffer);
                GL30.glBlitFramebuffer(0, 0, box[2], box[3], box[0], box[1], box[0] + box[2], box[1] + box[3],
                        GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            } finally {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                GL11.glPopAttrib();
                GL11.glDrawBuffer(drawBuffer);
                GL11.glReadBuffer(readBuffer);
            }
        }
    }
}
