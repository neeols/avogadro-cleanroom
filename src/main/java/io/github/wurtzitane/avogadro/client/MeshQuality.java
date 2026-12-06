package io.github.wurtzitane.avogadro.client;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

import org.joml.Matrix4f;

/** Selects bounded primitive meshes from projected size without changing molecular geometry. */
final class MeshQuality {
    /** Finite tier set bounds both CPU meshes and context-owned GPU shape buffers. */
    static final int[] TIERS = {14, 8, 16, 32, 64, 128};

    /** Bounded scalar geometry cache; no camera, GPU handles, or mutable screen state. */
    private static final Map<MoleculeStructure, Double> RADII = Collections
            .synchronizedMap(new LinkedHashMap<>(32, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<MoleculeStructure, Double> entry) {
                    return size() > 256;
                }
            });

    /** An export applies its frozen detail only while drawing on its owning thread. */
    private static final ThreadLocal<Integer> FROZEN = new ThreadLocal<>();

    /** Restores a surrounding capture's detail when nested drawing completes. */
    static final class Scope implements AutoCloseable {
        private final Integer previous = FROZEN.get();
        private boolean closed;

        /** Starts a capture using one supported tier. */
        Scope(int detail) {
            slot(detail);
            FROZEN.set(detail);
        }

        /** Restores the previous thread-local selection exactly once. */
        @Override
        public void close() {
            if (closed)
                return;
            closed = true;
            if (previous == null)
                FROZEN.remove();
            else
                FROZEN.set(previous);
        }
    }

    /** Releases model references on resource reload and disconnect; primitive tiers remain bounded. */
    static void clear() {
        RADII.clear();
    }

    private MeshQuality() {}

    /**
     * Returns a tier's stable storage slot.
     *
     * @param segments supported radial segment count
     * @return index in the bounded tier array
     * @throws IllegalArgumentException if the count is not a supported tier
     */
    static int slot(int segments) {
        for (int i = 0; i < TIERS.length; i++)
            if (TIERS[i] == segments)
                return i;
        throw new IllegalArgumentException("Unsupported mesh tier: " + segments);
    }

    /**
     * Rounds a configured segment ceiling down to a supported tier.
     *
     * @param value requested maximum segment count
     * @return supported count between 8 and 128
     */
    static int tier(int value) {
        int result = 8;
        for (int n = 16; n <= 128 && n <= value; n *= 2)
            result = n;
        return result;
    }

    /**
     * Returns the configured ceiling, frozen for each export.
     *
     * @return maximum supported radial segment count
     */
    static int maximum() {
        Integer frozen = FROZEN.get();
        return frozen == null ? tier(Config.MESH_MAX_SEGMENTS.get()) : frozen;
    }

    /**
     * Chooses the first allowed tier that meets the edge tolerance.
     *
     * @param radiusPixels projected atom radius in framebuffer pixels
     * @return selected radial segment count within the configured limits
     */
    static int forRadius(double radiusPixels) {
        Integer frozen = FROZEN.get();
        if (frozen != null)
            return frozen;
        int maximum = maximum(), minimum = Math.min(maximum, tier(Config.MESH_MIN_SEGMENTS.get()));
        double error = Config.MESH_PIXEL_ERROR.get();
        if (!Double.isFinite(error) || error <= 0)
            error = .25;
        for (int n = minimum; n < maximum; n *= 2)
            if (radiusPixels * (1 - Math.cos(Math.PI / n)) <= error)
                return n;
        return maximum;
    }

    /**
     * Chooses detail from the largest projected atom.
     *
     * @param molecule immutable source structure
     * @param transform current model-to-GUI transform
     * @param style atom and bond radius scales
     * @return supported radial segment count
     */
    static int select(MoleculeStructure molecule, Matrix4f transform, MoleculeStyle style) {
        double radius = RADII.computeIfAbsent(molecule, source -> {
            double largest = 0;
            for (var atom : source.atoms())
                largest = Math.max(largest, atom.element().radius());
            return largest;
        }) * style.atoms();
        double scale = Math.sqrt(transform.m00() * transform.m00() + transform.m01() * transform.m01()
                + transform.m10() * transform.m10() + transform.m11() * transform.m11()
                + transform.m20() * transform.m20() + transform.m21() * transform.m21());
        // The transform is in GUI pixels. Physical pixel density also affects visible faceting.
        Minecraft minecraft = Minecraft.getMinecraft();
        double density = minecraft.displayWidth
                / (double) Math.max(1, new ScaledResolution(minecraft).getScaledWidth());
        return forRadius(radius * scale * density);
    }
}
