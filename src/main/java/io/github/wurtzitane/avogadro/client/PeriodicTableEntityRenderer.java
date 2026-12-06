package io.github.wurtzitane.avogadro.client;

import javax.annotation.Nullable;

import io.github.wurtzitane.avogadro.client.compat.DemonicaRenderScope;
import io.github.wurtzitane.avogadro.entity.PeriodicTableEntity;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * Handles client-side rendering for periodic table entities in the 3D world.
 */
public final class PeriodicTableEntityRenderer extends Render<PeriodicTableEntity> {

    private static final java.util.Map<PeriodicTableEntity, CategoryFlash> CATEGORY_FLASHES = new java.util.WeakHashMap<>();

    /** Starts a local symbol pulse without changing the poster's cached artwork or server data. */
    static void flashCategory(PeriodicTableEntity entity, String category) {
        CATEGORY_FLASHES.computeIfAbsent(entity, ignored -> new CategoryFlash()).start(category, System.nanoTime());
    }

    /**
     * Creates a periodic table entity renderer.
     *
     * @param manager render manager
     */
    public PeriodicTableEntityRenderer(RenderManager manager) {
        super(manager);
    }

    /**
     * Renders the periodic table entity at the specified world coordinates.
     *
     * @param entity periodic table entity
     * @param x x coordinate position
     * @param y y coordinate position
     * @param z z coordinate position
     * @param yaw entity rotation yaw
     * @param partialTicks partial tick time interpolation factor
     */
    @Override
    public void doRender(PeriodicTableEntity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (DemonicaRenderScope.shadowPass())
            return;
        if (io.github.wurtzitane.avogadro.Config.PERIODIC_TABLE_GLOWING.get()
                && DemonicaRenderScope.deferWorldArtwork()) {
            PeriodicTableWorldArtwork.defer(this, entity, x, y, z, yaw, partialTicks);
            return;
        }
        try (var scope = DemonicaRenderScope.open();
                var unlit = io.github.wurtzitane.avogadro.Config.PERIODIC_TABLE_GLOWING.get()
                        ? io.github.wurtzitane.avogadro.client.compat.PulsarLighting.unlit()
                        : null;
                var ignored = new PeriodicTableGraphics()) {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            PeriodicTableGraphics.activeTexture(GL13.GL_TEXTURE1);
            if (io.github.wurtzitane.avogadro.Config.PERIODIC_TABLE_GLOWING.get())
                GL11.glDisable(GL11.GL_TEXTURE_2D);
            else
                GL11.glEnable(GL11.GL_TEXTURE_2D);
            // Sample the exposed side of the hanging entity, as vanilla paintings do.
            int light = posterLight(entity.world.getCombinedLight(new net.minecraft.util.math.BlockPos(entity), 0),
                    io.github.wurtzitane.avogadro.Config.PERIODIC_TABLE_GLOWING.get());
            net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(GL13.GL_TEXTURE1, light & 65535,
                    light >>> 16);
            PeriodicTableGraphics.activeTexture(GL13.GL_TEXTURE0);
            GL11.glTranslated(x, y, z);
            GL11.glRotatef(180 - yaw, 0, 1, 0);
            GL11.glTranslatef(0, 0, -PeriodicTableArtwork.WALL_OFFSET);
            CategoryFlash flash = CATEGORY_FLASHES.get(entity);
            if (flash != null && !flash.active(System.nanoTime())) {
                CATEGORY_FLASHES.remove(entity);
                flash = null;
            }
            PeriodicTableArtwork.drawBoard(entity.widthBlocks(), entity.heightBlocks(), true, flash,
                    PeriodicTableLighting.create(entity));
            PeriodicTableArtwork.drawHover(entity.widthBlocks(), entity.heightBlocks(),
                    PeriodicTableTarget.element(entity, partialTicks));
        }
        super.doRender(entity, x, y, z, yaw, partialTicks);
    }

    /** Full-bright posters use maximum sky light without adding warm block light in shader packs. */
    static int posterLight(int worldLight, boolean fullBright) {
        return fullBright ? 0x00f00000 : worldLight;
    }

    /**
     * Returns the entity texture resource location.
     *
     * @param entity periodic table entity
     * @return null resource location
     */
    @Nullable
    @Override
    protected ResourceLocation getEntityTexture(PeriodicTableEntity entity) {
        return null;
    }
}
