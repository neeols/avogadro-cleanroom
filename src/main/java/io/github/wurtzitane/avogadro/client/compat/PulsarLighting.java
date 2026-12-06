package io.github.wurtzitane.avogadro.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Reads Pulsar's client RGB tint without taking ownership of its lighting engine or chunk data. Absent providers and
 * SCALAR mode leave colors unchanged. Only the client rendering thread samples the installed provider; no Pulsar types
 * appear in Avogadro's common-side definitions.
 */
public final class PulsarLighting {
    private static final MethodHandle ACTIVE, SKY_ACTIVE, TINT;
    static {
        MethodHandle active = null, sky = null, tint = null;
        ClassLoader loader = PulsarLighting.class.getClassLoader();
        if (loader.getResource("com/sumirelabs/pulsar/rgb/RgbClient.class") != null) {
            try {
                Class<?> client = Class.forName("com.sumirelabs.pulsar.rgb.RgbClient", false, loader);
                var lookup = MethodHandles.publicLookup();
                active = lookup.findStatic(client, "active", MethodType.methodType(boolean.class));
                sky = lookup.findStatic(client, "skyActive", MethodType.methodType(boolean.class));
                tint = lookup.findStatic(client, "tintAbgr",
                        MethodType.methodType(int.class, int.class, double.class, double.class, double.class));
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
        ACTIVE = active;
        SKY_ACTIVE = sky;
        TINT = tint;
    }
    private PulsarLighting() {}

    /** Returns whether the current client world has received RGB block or sky lighting. */
    public static boolean available() {
        if (ACTIVE == null)
            return false;
        try {
            return (boolean) ACTIVE.invokeExact() || (boolean) SKY_ACTIVE.invokeExact();
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Applies the provider's local light hue to an RGB material color. Neutral light preserves the material; brightness
     * is supplied separately by the surface's lightmap coordinates.
     *
     * @param rgb material color in 0xRRGGBB order
     * @param x sample world X
     * @param y sample world Y
     * @param z sample world Z
     * @return locally tinted RGB color, or the supplied color with no active provider
     */
    public static int tint(int rgb, double x, double y, double z) {
        if (!available())
            return rgb;
        int abgr = 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >>> 16 & 255;
        try {
            int result = (int) TINT.invokeExact(abgr, x, y, z);
            return (result & 255) << 16 | result & 0xFF00 | result >>> 16 & 255;
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /**
     * Keeps cached artwork independent of whichever entity is currently being drawn. Also used around explicitly
     * sampled fixed-function surfaces so Pulsar's enclosing entity tint is not applied a second time. Ordinary item
     * rendering retains the provider's original scope and its held, dropped or framed-item lighting.
     *
     * @return render-thread scope which restores the provider's previous owner and tint when closed
     */
    public static UnlitScope unlit() {
        if (!available() || UnlitBridge.ENTER == null)
            return new UnlitScope(0);
        try {
            return new UnlitScope((int) UnlitBridge.ENTER.invokeExact());
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    /** Paired with Pulsar's own scoped API; no world, light data or material colors are changed. */
    public static final class UnlitScope implements AutoCloseable {
        private int token;

        private UnlitScope(int token) {
            this.token = token;
        }

        /** Restores the enclosing tint once, including when artwork creation fails. */
        @Override
        public void close() {
            int previous = token;
            token = 0;
            if (previous == 0)
                return;
            try {
                UnlitBridge.CLOSE.invokeExact(previous);
            } catch (Throwable failure) {
                throw propagate(failure);
            }
        }
    }

    /** Linked only on clients with Pulsar's object-rendering API. */
    private static final class UnlitBridge {
        private static final MethodHandle ENTER, CLOSE;
        static {
            MethodHandle enter = null, close = null;
            ClassLoader loader = PulsarLighting.class.getClassLoader();
            if (loader.getResource("com/sumirelabs/pulsar/rgb/RgbDrawContext.class") != null) {
                try {
                    Class<?> context = Class.forName("com.sumirelabs.pulsar.rgb.RgbDrawContext", false, loader);
                    enter = MethodHandles.publicLookup().findStatic(context, "enterUnlit",
                            MethodType.methodType(int.class));
                    close = MethodHandles.publicLookup().findStatic(context, "close",
                            MethodType.methodType(void.class, int.class));
                } catch (ReflectiveOperationException failure) {
                    throw new ExceptionInInitializerError(failure);
                }
            }
            ENTER = enter;
            CLOSE = close;
        }
    }

    /** Preserves provider failures instead of silently displaying incorrect lighting. */
    private static RuntimeException propagate(Throwable failure) {
        if (failure instanceof Error error)
            throw error;
        if (failure instanceof RuntimeException exception)
            return exception;
        return new IllegalStateException("Cannot sample Pulsar lighting", failure);
    }
}
