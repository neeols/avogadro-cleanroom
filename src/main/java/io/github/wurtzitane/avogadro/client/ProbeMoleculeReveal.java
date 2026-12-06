package io.github.wurtzitane.avogadro.client;

import org.lwjgl.opengl.GL11;

/** Reveals only the molecule inside the host HUD's animated bounds; owns no animation clock or HUD layout. */
public final class ProbeMoleculeReveal {
    private static Bounds bounds;
    private record Bounds(float x, float y, float width, float height, float visibility) {
    }
    private ProbeMoleculeReveal() {}

    /** Scopes the bounds TOP:CE has already animated, restoring the outer draw even if a provider fails. */
    public static void within(float x, float y, float width, float height, float visibility, Runnable draw) {
        Bounds previous = bounds;
        bounds = new Bounds(x, y, width, height, visibility);
        try {
            draw.run();
        } finally {
            bounds = previous;
        }
    }

    /** Clips and grows the model as TOP:CE opens its body. Other TOP implementations draw normally. */
    public static void draw(int x, int y, int width, int height, Runnable draw) {
        Bounds current = bounds;
        if (current == null) {
            draw.run();
            return;
        }
        boolean clip = Float.isFinite(current.width) && Float.isFinite(current.height) && current.width > 0
                && current.height > 0;
        float visible = Math.clamp(current.visibility, 0f, 1f);
        if (clip)
            visible *= Math.clamp((current.y + current.height - y) / height, 0f, 1f);
        if (visible <= 0)
            return;
        var savedClip = GuiClip.save();
        int mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            if (clip && !GuiClip.intersect(current.x, current.y, current.x + current.width, current.y + current.height))
                return;
            float cx = x + width / 2f;
            float cy = y + height / 2f;
            GL11.glTranslatef(cx, cy, 0);
            GL11.glScalef(visible, visible, 1);
            GL11.glTranslatef(-cx, -cy, 0);
            draw.run();
        } finally {
            GL11.glPopMatrix();
            GL11.glMatrixMode(mode);
            savedClip.close();
        }
    }
}
