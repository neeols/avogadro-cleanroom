package io.github.wurtzitane.avogadro.client;

import java.util.ArrayList;
import java.util.List;

import io.github.wurtzitane.avogadro.client.compat.DemonicaRenderScope;
import io.github.wurtzitane.avogadro.entity.PeriodicTableEntity;

import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/**
 * Draws full-bright poster artwork after Demonica's world post-processing. The normal world depth buffer is shared with
 * its final framebuffer, so the artwork remains hidden behind blocks and entities. Only visible main-pass submissions
 * are retained, and only until the end of the same world frame.
 */
public final class PeriodicTableWorldArtwork {
    /** Per-frame submissions belong exclusively to the client render thread. */
    private static final List<Draw> PENDING = new ArrayList<>();

    /** Original camera matrices also preserve third-person views and the poster's perspective. */
    private record Draw(PeriodicTableEntityRenderer renderer, PeriodicTableEntity entity, double x, double y, double z,
            float yaw, float partialTicks, float[] projection, float[] modelView) {
    }

    private PeriodicTableWorldArtwork() {}

    /** Retains a visible poster with its current camera, without drawing it into the graded world image. */
    static void defer(PeriodicTableEntityRenderer renderer, PeriodicTableEntity entity, double x, double y, double z,
            float yaw, float partialTicks) {
        float[] projection = new float[16], modelView = new float[16];
        GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, projection);
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, modelView);
        PENDING.add(new Draw(renderer, entity, x, y, z, yaw, partialTicks, projection, modelView));
    }

    /** A cancelled world pass cannot leave submissions for a later frame or another world. */
    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START)
            PENDING.clear();
    }

    /** Drops entity references immediately when their world is unloaded. */
    @SubscribeEvent
    public static void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote)
            PENDING.clear();
    }

    /**
     * Demonica completes its final pass before this event. Restore each submitted camera and draw into the existing
     * depth buffer, outside shader color grading, temporal filtering, bloom and depth of field. Every graphics change
     * and all per-frame entity references are released even if a draw fails.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void draw(RenderWorldLastEvent event) {
        if (PENDING.isEmpty())
            return;
        try (var scope = DemonicaRenderScope.open();
                var graphics = new PeriodicTableGraphics();
                var stack = MemoryStack.stackPush()) {
            GL20.glUseProgram(0);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            var matrix = stack.mallocFloat(16);
            for (Draw draw : PENDING) {
                if (draw.entity().isDead)
                    continue;
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glLoadMatrixf(matrix.clear().put(draw.projection()).flip());
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                GL11.glLoadMatrixf(matrix.clear().put(draw.modelView()).flip());
                draw.renderer().doRender(draw.entity(), draw.x(), draw.y(), draw.z(), draw.yaw(), draw.partialTicks());
            }
        } finally {
            PENDING.clear();
        }
    }
}
