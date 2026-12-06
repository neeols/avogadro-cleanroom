package io.github.wurtzitane.avogadro.client;

import org.lwjgl.opengl.GL11;

/**
 * Renders reference-card symbols in square bounds without changing their proportions.
 */
public final class ElementCardIcons {

    /** Default stroke thickness factor. */
    private static final float STROKE = 0.045f;

    /** Active pixel grid alignment capture instance. */
    private static PixelGrid grid;

    /** Current stroke thickness value. */
    private static float stroke = STROKE;
    /** Active icon ink, restored after coverage fringes. */
    private static int ink;
    /** Width of one physical pixel in icon coordinates. */
    private static float fringe;

    private ElementCardIcons() {}

    /**
     * Draws an oxide character icon code within the specified bounds.
     *
     * @param code oxide property code
     * @param x x coordinate position
     * @param y y coordinate position
     * @param size icon square dimension size
     * @param color ARGB color integer
     */
    public static void drawOxide(String code, float x, float y, float size, int color) {
        begin(x, y, size, color);
        try {
            switch (code) {
                case "sb" -> disc(0.5f, 0.5f, 0.36f, 0, Math.PI * 2);
                case "wb" -> disc(0.5f, 0.5f, 0.36f, -Math.PI / 2, Math.PI / 2);
                case "eq" -> {
                    disc(0.5f, 0.5f, 0.36f, -Math.PI / 2, Math.PI / 2);
                    arc(0.5f, 0.5f, 0.36f, 0, Math.PI * 2);
                }
                case "wa" -> {
                    polygon(circle(.5f, .5f, .36f, Math.PI / 2, Math.PI * 1.5));
                }
                case "sa" -> arc(0.5f, 0.5f, 0.36f, 0, Math.PI * 2);
                case "none" -> {
                    arc(0.5f, 0.5f, 0.36f, 0, Math.PI * 2);
                    line(0.25f, 0.75f, 0.75f, 0.25f);
                }
                default -> {
                }
            }
        } finally {
            end();
        }
    }

    /**
     * Draws a crystal structure icon code within the specified bounds.
     *
     * @param code crystal structure code
     * @param x x coordinate position
     * @param y y coordinate position
     * @param size icon square dimension size
     * @param color ARGB color integer
     */
    public static void drawCrystal(String code, float x, float y, float size, int color) {
        // Older callers may use the packing abbreviation; the reference cards share one hexagonal emblem.
        if ("hcp".equals(code))
            code = "hex";
        begin(x, y, size, color);
        try {
            switch (code) {
                case "hex", "rhomb" -> {
                    float[][] vertices = {{0.5f, 0.05f}, {0.89f, 0.275f}, {0.89f, 0.725f}, {0.5f, 0.95f},
                            {0.11f, 0.725f}, {0.11f, 0.275f}};
                    polygon(vertices);
                    if (!code.equals("rhomb")) {
                        // Three diagonals meet at the centre, giving six radial spokes.
                        for (int i = 0; i < 3; i++) {
                            line(vertices[i], vertices[i + 3]);
                        }
                    } else {
                        line(vertices[0], vertices[2]);
                        line(vertices[2], vertices[4]);
                        line(vertices[4], vertices[0]);
                    }
                }
                case "diamond" -> {
                    float[][] vertices = {{0.10f, 0.08f}, {0.83f, 0.26f}, {0.96f, 0.95f}, {0.23f, 0.80f}};
                    polygon(vertices);
                    for (float[] vertex : vertices) {
                        line(vertex[0], vertex[1], 0.58f, 0.68f);
                    }
                }
                case "mono" -> {
                    float height = (float) (Math.sqrt(3) * .225);
                    polygon(new float[][]{{.05f, .5f}, {.275f, .5f - height}, {.725f, .5f - height}, {.95f, .5f},
                            {.725f, .5f + height}, {.275f, .5f + height}});
                }
                case "bcc", "neutron-cluster" -> bodyCentredCube();
                case "fcc" -> {
                    visibleCube(0.07f, 0.07f, 0.23f, 0.23f, 0.70f, 0.70f);
                    disc(0.58f, 0.58f, 0.105f, 0, Math.PI * 2);
                }
                case "cubic" -> visibleCube(0.25f, 0.06f, 0.07f, 0.24f, 0.70f, 0.70f);
                case "ortho" -> visibleCube(0.27f, 0.04f, 0.08f, 0.23f, 0.59f, 0.72f);
                case "tetr" -> visibleCube(0.46f, 0.04f, 0.27f, 0.23f, 0.31f, 0.72f);
                default -> {
                }
            }
        } finally {
            end();
        }
    }

    /**
     * Draws a reference state icon code within the specified bounds.
     *
     * @param code reference state code
     * @param x x coordinate position
     * @param y y coordinate position
     * @param size icon square dimension size
     * @param color ARGB color integer
     */
    public static void drawState(String code, float x, float y, float size, int color) {
        begin(x, y, size, color);
        try {
            switch (code) {
                case "solid" -> horizontal(.10f, .90f, .5f);
                case "synthetic" -> {
                    horizontal(.10f, .90f, .43f);
                    horizontal(.10f, .90f, .57f);
                }
                case "gas" -> {
                    // One integer pitch keeps every dash and gap equal at small UI sizes.
                    float dash = grid == null ? .10f : pixelLength(.10f);
                    float gap = grid == null ? .07f : pixelLength(.07f);
                    float left = (1 - (5 * dash + 4 * gap)) / 2;
                    if (grid != null)
                        left = grid.snapX(left);
                    float top = grid == null ? .5f - stroke / 2 : grid.snapY(.5f - stroke / 2);
                    for (int i = 0; i < 5; i++) {
                        rectangle(left + i * (dash + gap), top, dash, stroke);
                    }
                }
                case "liquid" -> liquid();
                default -> {
                }
            }
        } finally {
            end();
        }
    }

    /** Draws two smooth liquid waves with shared tangent normals at every sample. */
    private static void liquid() {
        float core = Math.max(0, (stroke - fringe) / 2), outside = (stroke + fringe) / 2;
        for (int i = 0; i < 64; i++) {
            float t = i / 64f, next = (i + 1) / 64f;
            float[] a = wavePoint(t), b = wavePoint(next), an = waveNormal(t), bn = waveNormal(next);
            band(a, an, b, bn, -outside, -core, 0, 1);
            band(a, an, b, bn, -core, core, 1, 1);
            band(a, an, b, bn, core, outside, 1, 0);
        }
        coverage(1);
    }

    /** Returns a point along the liquid marker, in icon coordinates. */
    private static float[] wavePoint(float t) {
        return new float[]{.1f + .8f * t, .5f + .06f * (float) Math.sin(t * Math.PI * 4)};
    }

    /** Returns the unit normal to the liquid marker's analytic tangent. */
    private static float[] waveNormal(float t) {
        float slope = .06f * (float) (Math.PI * 4 * Math.cos(t * Math.PI * 4));
        float length = (float) Math.hypot(.8f, slope);
        return new float[]{-slope / length, .8f / length};
    }

    /** Draws a 3D wireframe visible cube structure. */
    private static void visibleCube(float backX, float backY, float frontX, float frontY, float width, float height) {
        if (backX < frontX) {
            polygon(new float[][]{{backX, backY}, {backX + width, backY}, {frontX + width, frontY},
                    {frontX + width, frontY + height}, {frontX, frontY + height}, {backX, backY + height}});
            line(frontX, frontY, backX, backY);
            line(frontX, frontY, frontX + width, frontY);
            line(frontX, frontY, frontX, frontY + height);
        } else {
            polygon(new float[][]{{frontX, frontY}, {backX, backY}, {backX + width, backY},
                    {backX + width, backY + height}, {frontX + width, frontY + height}, {frontX, frontY + height}});
            line(frontX + width, frontY, backX + width, backY);
            line(frontX + width, frontY, frontX, frontY);
            line(frontX + width, frontY, frontX + width, frontY + height);
        }
    }

    /** Draws a body-centred cubic lattice icon. */
    private static void bodyCentredCube() {
        float[][] back = {{0.08f, 0.08f}, {0.74f, 0.08f}, {0.74f, 0.74f}, {0.08f, 0.74f}};
        float[][] front = {{0.26f, 0.26f}, {0.92f, 0.26f}, {0.92f, 0.92f}, {0.26f, 0.92f}};
        polygon(back);
        polygon(front);
        for (int i = 0; i < 4; i++) {
            line(back[i], front[i]);
            disc(back[i][0], back[i][1], 0.035f, 0, Math.PI * 2);
            disc(front[i][0], front[i][1], 0.035f, 0, Math.PI * 2);
        }
        disc(0.5f, 0.5f, 0.09f, 0, Math.PI * 2);
    }

    /**
     * Draws a convex closed outline with shared mitered corners. All edges use the same centreline and coverage width;
     * snapping individual edges would break their joins.
     */
    private static void polygon(float[][] vertices) {
        float[][] miters = miters(vertices);
        float core = Math.max(0, (stroke - fringe) / 2), outside = (stroke + fringe) / 2;
        for (int i = 0; i < vertices.length; i++) {
            int next = (i + 1) % vertices.length;
            band(vertices[i], miters[i], vertices[next], miters[next], -outside, -core, 0, 1);
            band(vertices[i], miters[i], vertices[next], miters[next], -core, core, 1, 1);
            band(vertices[i], miters[i], vertices[next], miters[next], core, outside, 1, 0);
        }
        coverage(1);
    }

    /** Calculates shared offsets for a convex contour's inner and outer edges. */
    private static float[][] miters(float[][] vertices) {
        float[][] normals = new float[vertices.length][2];
        for (int i = 0; i < vertices.length; i++) {
            float[] a = vertices[i], b = vertices[(i + 1) % vertices.length];
            float length = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            normals[i][0] = -(b[1] - a[1]) / length;
            normals[i][1] = (b[0] - a[0]) / length;
        }
        float[][] miters = new float[vertices.length][2];
        for (int i = 0; i < vertices.length; i++) {
            float[] a = normals[(i + vertices.length - 1) % vertices.length], b = normals[i];
            float divisor = 1 + a[0] * b[0] + a[1] * b[1];
            miters[i][0] = (a[0] + b[0]) / divisor;
            miters[i][1] = (a[1] + b[1]) / divisor;
        }
        return miters;
    }

    /** Emits one coverage strip between two offset edges, with no overlapping corner caps. */
    private static void band(float[] a, float[] an, float[] b, float[] bn, float inner, float outer, float innerAlpha,
            float outerAlpha) {
        coverage(innerAlpha);
        vertex(a[0] + an[0] * inner, a[1] + an[1] * inner);
        vertex(b[0] + bn[0] * inner, b[1] + bn[1] * inner);
        coverage(outerAlpha);
        vertex(b[0] + bn[0] * outer, b[1] + bn[1] * outer);
        coverage(innerAlpha);
        vertex(a[0] + an[0] * inner, a[1] + an[1] * inner);
        coverage(outerAlpha);
        vertex(b[0] + bn[0] * outer, b[1] + bn[1] * outer);
        vertex(a[0] + an[0] * outer, a[1] + an[1] * outer);
    }

    /** Draws a line between two point arrays. */
    private static void line(float[] from, float[] to) {
        line(from[0], from[1], to[0], to[1]);
    }

    /** Draws a line segment with explicit coordinates. */
    private static void line(float x1, float y1, float x2, float y2) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length == 0) {
            return;
        }
        float normalX = -(y2 - y1) / length, normalY = (x2 - x1) / length;
        float[] a = {x1, y1}, b = {x2, y2}, normal = {normalX, normalY};
        float core = Math.max(0, (stroke - fringe) / 2), outside = (stroke + fringe) / 2;
        band(a, normal, b, normal, -outside, -core, 0, 1);
        band(a, normal, b, normal, -core, core, 1, 1);
        band(a, normal, b, normal, core, outside, 1, 0);
        coverage(1);
    }

    /** Aligns an isolated state marker to whole pixels; connected outlines retain shared endpoints. */
    private static void horizontal(float left, float right, float y) {
        float top = y - stroke / 2, length = right - left;
        if (grid != null) {
            left = grid.snapX(left);
            top = grid.snapY(top);
        }
        rectangle(left, top, grid == null ? length : pixelLength(length), stroke);
    }

    /** Computes pixel-snapped length. */
    private static float pixelLength(float length) {
        return Math.max(1, Math.round(length * grid.scale())) / grid.scale();
    }

    /** Draws a filled rectangle region. */
    private static void rectangle(float x, float y, float width, float height) {
        vertex(x, y);
        vertex(x, y + height);
        vertex(x + width, y + height);
        vertex(x, y);
        vertex(x + width, y + height);
        vertex(x + width, y);
    }

    /** Samples a complete circle or a semicircle whose closing edge is its diameter. */
    private static float[][] circle(float x, float y, float radius, double start, double finish) {
        boolean full = finish - start > Math.PI * 1.99;
        int count = full ? 96 : 49;
        float[][] vertices = new float[count][2];
        for (int i = 0; i < count; i++) {
            double angle = start + (finish - start) * i / (full ? count : count - 1);
            vertices[i][0] = x + radius * (float) Math.cos(angle);
            vertices[i][1] = y + radius * (float) Math.sin(angle);
        }
        return vertices;
    }

    /** Fills a circular contour with one continuous coverage edge, including a half-disc's diameter. */
    private static void disc(float x, float y, float radius, double start, double finish) {
        float[][] vertices = circle(x, y, radius, start, finish), miters = miters(vertices);
        float half = fringe / 2;
        float centreX = 0, centreY = 0;
        for (float[] point : vertices) {
            centreX += point[0] / vertices.length;
            centreY += point[1] / vertices.length;
        }
        for (int i = 0; i < vertices.length; i++) {
            int next = (i + 1) % vertices.length;
            float[] a = vertices[i], b = vertices[next], an = miters[i], bn = miters[next];
            coverage(1);
            vertex(centreX, centreY);
            vertex(a[0] + an[0] * half, a[1] + an[1] * half);
            vertex(b[0] + bn[0] * half, b[1] + bn[1] * half);
            band(a, an, b, bn, -half, half, 0, 1);
        }
        coverage(1);
    }

    /** Sets coverage alpha without changing the selected icon ink. */
    private static void coverage(float alpha) {
        GL11.glColor4f((ink >>> 16 & 255) / 255f, (ink >>> 8 & 255) / 255f, (ink & 255) / 255f,
                (ink >>> 24) / 255f * alpha);
    }

    /** Draws an annular arc with continuous inner and outer coverage edges. */
    private static void arc(float x, float y, float radius, double start, double finish) {
        float core = Math.max(0, (stroke - fringe) / 2), outside = (stroke + fringe) / 2;
        float[] centre = {x, y};
        for (int i = 0; i < 96; i++) {
            double a = start + (finish - start) * i / 96;
            double b = start + (finish - start) * (i + 1) / 96;
            float[] an = {(float) Math.cos(a), (float) Math.sin(a)};
            float[] bn = {(float) Math.cos(b), (float) Math.sin(b)};
            band(centre, an, centre, bn, radius - outside, radius - core, 0, 1);
            band(centre, an, centre, bn, radius - core, radius + core, 1, 1);
            band(centre, an, centre, bn, radius + core, radius + outside, 1, 0);
        }
        coverage(1);
    }

    /** Emits a 2D vertex. */
    private static void vertex(float x, float y) {
        GL11.glVertex2f(x, y);
    }

    /** Initializes rendering states before drawing an icon. */
    private static void begin(float x, float y, float size, int color) {
        ink = (color & 0xff000000) == 0 ? color | 0xff000000 : color;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_POLYGON_SMOOTH);
        coverage(1);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0);
        GL11.glScalef(size, size, 1);
        grid = PixelGrid.capture();
        fringe = grid == null ? 1 / Math.max(1, size) : 1 / grid.scale();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        stroke = grid == null ? STROKE : pixelLength(STROKE);
        // Use one whole-pixel width for every stroke in this icon.
        GL11.glBegin(GL11.GL_TRIANGLES);
    }

    /** Restores rendering states after drawing an icon. */
    private static void end() {
        GL11.glEnd();
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        grid = null;
        stroke = STROKE;
    }
}
