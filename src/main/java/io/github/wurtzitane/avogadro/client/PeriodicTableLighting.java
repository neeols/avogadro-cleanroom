package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.client.compat.PulsarLighting;
import io.github.wurtzitane.avogadro.entity.PeriodicTableEntity;

/** Per-vertex world lighting for the poster, with shader shadows left to the normal entity pass. */
final class PeriodicTableLighting {
    private final double x, y, z, cosine, sine;
    private final net.minecraft.world.World world;
    private final boolean sampledRgb;
    private final java.util.Map<net.minecraft.util.math.BlockPos, Integer> lightSamples = new java.util.HashMap<>();

    private PeriodicTableLighting(PeriodicTableEntity entity) {
        world = entity.world;
        sampledRgb = PulsarLighting.available()
                && !io.github.wurtzitane.avogadro.client.compat.DemonicaRenderScope.deferWorldArtwork();
        double angle = Math.toRadians(180 - entity.facingDirection.getHorizontalAngle());
        cosine = Math.cos(angle);
        sine = Math.sin(angle);
        // Sample the exposed face rather than the opaque support block.
        x = entity.posX + entity.facingDirection.getXOffset() * .25;
        y = entity.posY;
        z = entity.posZ + entity.facingDirection.getZOffset() * .25;
    }

    /** Full-bright is an explicit unlit option; ordinary posters participate in world lighting and shadows. */
    static PeriodicTableLighting create(PeriodicTableEntity entity) {
        return io.github.wurtzitane.avogadro.Config.PERIODIC_TABLE_GLOWING.get()
                ? null
                : new PeriodicTableLighting(entity);
    }

    /** Shader packs sample their RGB field themselves; the fixed-function path samples each vertex instead. */
    int color(float localX, float localY, int material) {
        return sampledRgb
                ? PulsarLighting.tint(material, x + cosine * localX, y + localY, z - sine * localX)
                : material;
    }

    /** True only when vertex RGB replaces the provider's enclosing, uniform entity tint. */
    boolean samplesRgb() {
        return sampledRgb;
    }

    /**
     * Interpolates the exposed block-center light field. Fixed quarter-block stencils jump when their floored
     * coordinates cross a boundary; using fractional weights keeps a broad luminous wall even and light gradients
     * continuous as the surface crosses blocks. RGB remains owned by the installed provider.
     */
    int light(float localX, float localY) {
        boolean alongX = Math.abs(cosine) > .5;
        double horizontal = (alongX ? x + cosine * localX : z - sine * localX) - .5;
        double vertical = y + localY - .5;
        int base = (int) Math.floor(horizontal), baseY = (int) Math.floor(vertical);
        double fraction = horizontal - base, fractionY = vertical - baseY;
        double block = 0, sky = 0;
        for (int dh = 0; dh < 2; dh++)
            for (int dy = 0; dy < 2; dy++) {
                // Stay in the exposed-side column; interpolating through the normal would include the opaque support.
                var point = new net.minecraft.util.math.BlockPos(alongX ? base + dh : Math.floor(x), baseY + dy,
                        alongX ? Math.floor(z) : base + dh);
                int packed = lightSamples.computeIfAbsent(point, position -> world.getCombinedLight(position, 0));
                double weight = (dh == 0 ? 1 - fraction : fraction) * (dy == 0 ? 1 - fractionY : fractionY);
                block += (packed & 0xffff) * weight;
                sky += (packed >>> 16 & 0xffff) * weight;
            }
        return (int) Math.round(block) | (int) Math.round(sky) << 16;
    }
}
