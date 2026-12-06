package io.github.wurtzitane.avogadro.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Balances Avogadro draws with Demonica’s optional shared-context hooks. With no compatible GL state manager present
 * the scope is inert; an installed but incompatible API fails during linking instead of silently drawing with an
 * unbalanced state cache. Use try-with-resources on the rendering thread that opened the scope.
 */
public final class DemonicaRenderScope implements AutoCloseable {
    private static final MethodHandle BEGIN;
    private static final MethodHandle END;
    /** Native draw-buffer query and managed setter agree before capture attributes are saved. */
    private static final MethodHandle DRAW_BUFFER_QUERY, DRAW_BUFFER_SET;
    private static final Class<?> WORLD_PIPELINE;
    private static final MethodHandle MANAGER;
    private static final MethodHandle PIPELINE;
    private static final MethodHandle OVERRIDE;
    private static final MethodHandle INPUTS;
    private static final MethodHandle SET_INPUTS;
    private static final MethodHandle RESTORE;
    private static final MethodHandle SHADOW;

    static {
        MethodHandle begin = null, end = null, drawQuery = null, drawSet = null;
        ClassLoader loader = DemonicaRenderScope.class.getClassLoader();
        if (loader.getResource("com/gtnewhorizons/angelica/glsm/GLStateManager.class") != null) {
            try {
                Class<?> state = Class.forName("com.gtnewhorizons.angelica.glsm.GLStateManager", false, loader);
                var lookup = MethodHandles.publicLookup();
                var signature = MethodType.methodType(void.class);
                begin = lookup.findStatic(state, "beginForeignDraw", signature);
                end = lookup.findStatic(state, "endForeignDraw", signature);
                // Resolve the native query through a handle: redirected GL getters return the stale cache here.
                try {
                    drawSet = lookup.findStatic(state, "glDrawBuffer", MethodType.methodType(void.class, int.class));
                    Class<?> nativeGl = Class.forName("org.lwjgl.opengl.GL11C", false, loader);
                    drawQuery = lookup.findStatic(nativeGl, "glGetInteger",
                            MethodType.methodType(int.class, int.class));
                } catch (NoSuchMethodException missing) {
                    drawSet = null;
                }
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
        BEGIN = begin;
        END = end;
        DRAW_BUFFER_QUERY = drawQuery;
        DRAW_BUFFER_SET = drawSet;
        Class<?> pipeline = null;
        MethodHandle manager = null, current = null, override = null, inputs = null, setInputs = null, restore = null,
                shadow = null;
        if (loader.getResource("net/coderbot/iris/pipeline/DeferredWorldRenderingPipeline.class") != null) {
            try {
                var lookup = MethodHandles.publicLookup();
                Class<?> iris = Class.forName("net.coderbot.iris.Iris", false, loader);
                var accessor = iris.getMethod("getPipelineManager");
                Class<?> owner = accessor.getReturnType();
                pipeline = Class.forName("net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline", false, loader);
                Class<?> availability = Class.forName("net.coderbot.iris.gbuffer_overrides.matching.InputAvailability",
                        false, loader);
                manager = lookup.unreflect(accessor).asType(MethodType.methodType(Object.class));
                current = lookup.unreflect(owner.getMethod("getPipelineNullable"))
                        .asType(MethodType.methodType(Object.class, Object.class));
                override = lookup.findVirtual(pipeline, "shouldOverrideShaders", MethodType.methodType(boolean.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
                inputs = lookup
                        .findConstructor(availability, MethodType.methodType(void.class, boolean.class, boolean.class))
                        .asType(MethodType.methodType(Object.class, boolean.class, boolean.class));
                setInputs = lookup.findVirtual(pipeline, "setInputs", MethodType.methodType(void.class, availability))
                        .asType(MethodType.methodType(void.class, Object.class, Object.class));
                restore = lookup.findVirtual(pipeline, "restorePassAfterForeignDraw", MethodType.methodType(void.class))
                        .asType(MethodType.methodType(void.class, Object.class));
                Class<?> shadows = Class.forName("net.coderbot.iris.shadows.ShadowRenderingState", false, loader);
                shadow = lookup.findStatic(shadows, "areShadowsCurrentlyBeingRendered",
                        MethodType.methodType(boolean.class));
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
        WORLD_PIPELINE = pipeline;
        MANAGER = manager;
        PIPELINE = current;
        OVERRIDE = override;
        INPUTS = inputs;
        SET_INPUTS = setInputs;
        RESTORE = restore;
        SHADOW = shadow;
    }

    private final Thread owner = Thread.currentThread();
    private boolean closed;

    private DemonicaRenderScope() {
        begin();
    }

    /** Begins a scope owned by the calling thread. Closing it twice is harmless. */
    public static DemonicaRenderScope open() {
        return new DemonicaRenderScope();
    }

    /** Ends this scope on its opening thread. Cross-thread closure is rejected before changing its closed state. */
    @Override
    public void close() {
        if (closed)
            return;
        if (Thread.currentThread() != owner)
            throw new IllegalStateException("Render scope closed on another thread");
        closed = true;
        end();
    }

    /**
     * Reports whether legacy pixel-transfer state is available to a capture pass. Demonica replaces fixed-function
     * pixel transfer and rejects the old reset calls.
     *
     * @return true for the native fixed-function backend, false for managed state
     */
    public static boolean supportsLegacyPixelTransfer() {
        return BEGIN == null;
    }

    /** Calls the optional begin hook; explicit callers must pair it with end in a finally block. */
    public static void begin() {
        invoke(BEGIN);
    }

    /** Calls the optional end hook. Prefer an AutoCloseable scope when manual pairing is unnecessary. */
    public static void end() {
        invoke(END);
    }

    /**
     * Aligns Demonica's draw-buffer cache with the currently bound framebuffer before saving capture state. Framebuffer
     * bindings retain their own draw selections; a cached selection from another framebuffer must not be replayed by
     * the attribute stack. With no managed backend this does nothing.
     */
    public static void synchronizeDrawBuffer() {
        if (DRAW_BUFFER_QUERY == null)
            return;
        try {
            // Demonica only replays this cached selection for framebuffer zero. Calling glDrawBuffer
            // on another framebuffer would collapse its multiple render targets to one attachment.
            int framebuffer = (int) DRAW_BUFFER_QUERY.invokeExact(0x8CA6); // GL_DRAW_FRAMEBUFFER_BINDING
            if (framebuffer != 0)
                return;
            int buffer = (int) DRAW_BUFFER_QUERY.invokeExact(0x0C01); // GL_DRAW_BUFFER
            DRAW_BUFFER_SET.invokeExact(buffer);
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Reports a main world pass whose final shader grading runs before RenderWorldLastEvent. Shadow passes keep their
     * normal geometry; detached windows and ordinary rendering return false.
     *
     * @return whether full-bright artwork can be deferred until after world post-processing
     */
    public static boolean deferWorldArtwork() {
        if (MANAGER == null)
            return false;
        try {
            Object manager = MANAGER.invokeExact();
            Object pipeline = PIPELINE.invokeExact(manager);
            return WORLD_PIPELINE.isInstance(pipeline) && (boolean) OVERRIDE.invokeExact(pipeline)
                    && !(boolean) SHADOW.invokeExact();
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Reports the optional shader loader's caster pass. A printed wall decal receives its support's shadows without
     * inserting a second coplanar caster, which would shadow that same receiving plane.
     *
     * @return whether the current draw is building a shadow map
     */
    public static boolean shadowPass() {
        if (SHADOW == null)
            return false;
        try {
            return (boolean) SHADOW.invokeExact();
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Reads driver state when a managed backend may have a different cached value. Capture owners use this for
     * pixel-transfer settings which must be restored exactly after readback.
     *
     * @param parameter OpenGL integer-state name
     * @return the driver's current value
     */
    public static int driverInteger(int parameter) {
        if (DRAW_BUFFER_QUERY == null)
            return org.lwjgl.opengl.GL11.glGetInteger(parameter);
        try {
            return (int) DRAW_BUFFER_QUERY.invokeExact(parameter);
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Returns the enabled shader pack's selected name for local presentation preferences. Empty means shaders are
     * disabled or this provider does not expose its configuration; world rendering itself remains independent.
     *
     * @return enabled pack name, or an empty string
     */
    public static String shaderPackName() {
        if (ShaderName.CONFIG == null)
            return "";
        try {
            Object config = ShaderName.CONFIG.invokeExact();
            if (config == null || !(boolean) ShaderName.ENABLED.invokeExact(config))
                return "";
            Object selected = ShaderName.NAME.invokeExact(config);
            return ((java.util.Optional<?>) selected).map(Object::toString).orElse("");
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /** Optional configuration access is resolved separately from the mandatory rendering hooks. */
    private static final class ShaderName {
        private static final MethodHandle CONFIG, ENABLED, NAME;
        static {
            MethodHandle config = null, enabled = null, name = null;
            if (WORLD_PIPELINE != null) {
                try {
                    Class<?> iris = Class.forName("net.coderbot.iris.Iris", false,
                            DemonicaRenderScope.class.getClassLoader());
                    var accessor = iris.getMethod("getIrisConfig");
                    var lookup = MethodHandles.publicLookup();
                    Class<?> type = accessor.getReturnType();
                    enabled = lookup.unreflect(type.getMethod("areShadersEnabled"))
                            .asType(MethodType.methodType(boolean.class, Object.class));
                    name = lookup.unreflect(type.getMethod("getShaderPackName"))
                            .asType(MethodType.methodType(Object.class, Object.class));
                    config = lookup.unreflect(accessor).asType(MethodType.methodType(Object.class));
                } catch (ReflectiveOperationException unavailable) {
                    config = null;
                }
            }
            CONFIG = config;
            ENABLED = enabled;
            NAME = name;
        }
    }

    /** Selects the optional shader pass matching the texture and lightmap inputs of a world surface. */
    public static void worldSurface(boolean textured, boolean lightmap) {
        if (MANAGER == null)
            return;
        try {
            Object manager = MANAGER.invokeExact();
            Object pipeline = PIPELINE.invokeExact(manager);
            if (!WORLD_PIPELINE.isInstance(pipeline)
                    || !(boolean) OVERRIDE.invokeExact(pipeline) && !(boolean) SHADOW.invokeExact())
                return;
            Object inputs = INPUTS.invokeExact(textured, lightmap);
            SET_INPUTS.invokeExact(pipeline, inputs);
            RESTORE.invokeExact(pipeline);
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    private static void invoke(MethodHandle operation) {
        if (operation == null)
            return;
        try {
            operation.invokeExact();
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    private static RuntimeException propagate(Throwable failure) {
        if (failure instanceof Error error)
            throw error;
        if (failure instanceof RuntimeException exception)
            return exception;
        return new IllegalStateException("Demonica render scope failed", failure);
    }
}
