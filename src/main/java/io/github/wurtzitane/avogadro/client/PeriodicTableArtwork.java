package io.github.wurtzitane.avogadro.client;

import java.nio.ByteBuffer;

import io.github.wurtzitane.avogadro.client.compat.DemonicaRenderScope;
import io.github.wurtzitane.avogadro.client.compat.PulsarLighting;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

import org.lwjgl.opengl.*;

/** Generated once from the live resource-pack font, then shared by every poster and held item. */
public final class PeriodicTableArtwork {

    /** Native paintings place the front face another half model pixel outward from the hanging entity's center. */
    static final float WALL_OFFSET = 1f / 32f;
    private static final int FRAME_COLOR = 0x696F62;

    /** Normal world geometry carries both texture and per-vertex lightmap coordinates. */
    private static final net.minecraft.client.renderer.vertex.VertexFormat LIT_SURFACE = new net.minecraft.client.renderer.vertex.VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.TEX_2F)
            .addElement(DefaultVertexFormats.TEX_2S).addElement(DefaultVertexFormats.COLOR_4UB)
            .addElement(DefaultVertexFormats.NORMAL_3B).addElement(DefaultVertexFormats.PADDING_1B);

    /** Aspect ratio constant calculated from layout width and height units. */
    public static final float ASPECT = PeriodicTableLayout.WIDTH_UNITS / PeriodicTableLayout.HEIGHT_UNITS;

    /** OpenGL texture ID, framebuffer ID, and tracking revision counter. */
    private static int texture, revision, frameTexture;

    /** Reused only while a category is pulsing; the world always draws one opaque artwork surface. */
    private static int transitionTexture;

    private static final java.util.Map<Highlight, Integer> FLASH_TEXTURES = new java.util.LinkedHashMap<>(4, .75f,
            true);

    /** Active periodic table layout configuration. */
    private static PeriodicTableLayout.Layout layout;

    /** Element catalog revision tracker ID. */
    private static long elementRevision = -1;
    private static long themeRevision = -1;

    private PeriodicTableArtwork() {}

    /**
     * Returns the current artwork revision counter.
     *
     * @return current revision value
     */
    public static int revision() {
        return revision;
    }

    /**
     * Computes the current aspect ratio.
     *
     * @return artwork width divided by its height
     */
    public static float aspect() {
        return PeriodicTableLayout.WIDTH_UNITS / PeriodicTableLayout.heightUnits();
    }

    /** Clears and deletes allocated framebuffers and textures, incrementing the revision. */
    public static void clear() {
        PeriodicTableIcon.clear();
        if (texture != 0)
            net.minecraft.client.renderer.GlStateManager.deleteTexture(texture);
        for (int image : FLASH_TEXTURES.values())
            net.minecraft.client.renderer.GlStateManager.deleteTexture(image);
        FLASH_TEXTURES.clear();
        if (transitionTexture != 0)
            net.minecraft.client.renderer.GlStateManager.deleteTexture(transitionTexture);
        transitionTexture = 0;
        if (frameTexture != 0)
            net.minecraft.client.renderer.GlStateManager.deleteTexture(frameTexture);
        frameTexture = 0;
        texture = 0;
        layout = null;
        revision++;
    }

    /**
     * Returns or generates the periodic table artwork texture.
     *
     * @return OpenGL texture ID
     */
    public static int texture() {
        long currentElements = io.github.wurtzitane.avogadro.api.ElementCatalog.revision();
        if (texture != 0 && elementRevision == currentElements && themeRevision == UiThemes.paintRevision())
            return texture;
        if (texture != 0)
            clear();
        elementRevision = currentElements;
        themeRevision = UiThemes.paintRevision();
        if (!OpenGlHelper.framebufferSupported)
            return 0;
        int width = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE) >= 2048 ? 2048 : 1024;
        layout = PeriodicTableLayout.fit(width, Math.round(width / aspect()));
        texture = createTexture(layout, null);
        return texture;
    }

    /** Bakes both ordinary and highlighted artwork through the same renderer and pixel grid. */
    private static int createTexture(PeriodicTableLayout.Layout target, CategoryFlash flash) {
        return renderTexture(target, flash, 0, 0, 0, 0);
    }

    /**
     * Blends the two cached artwork images before world lighting or shader processing. Reusing one target keeps
     * animation storage bounded and avoids drawing a second translucent surface over the painting.
     */
    private static int transition(int base, int peak, float amount) {
        transitionTexture = renderTexture(layout, null, base, peak, amount, transitionTexture);
        return transitionTexture;
    }

    /** Bakes source artwork or updates the shared transition target with a complete, opaque image. */
    private static int renderTexture(PeriodicTableLayout.Layout target, CategoryFlash flash, int base, int peak,
            float amount, int reusable) {
        int image = reusable, framebuffer = 0;
        try (var scope = DemonicaRenderScope.open();
                var unlit = PulsarLighting.unlit();
                var ignored = new PeriodicTableGraphics();
                var theme = UiThemes.artwork("periodic_table")) {
            int width = target.width(), height = target.height();
            GL20.glUseProgram(0);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            if (image == 0)
                image = GL11.glGenTextures();
            PeriodicTableGraphics.bind(image);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                // Preserve fine lettering at oblique angles without enlarging the cached artwork.
                float maximum = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
                GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                        Math.min(16, maximum));
            }
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            if (reusable == 0)
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA,
                        GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            framebuffer = OpenGlHelper.glGenFramebuffers();
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, framebuffer);
            OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER, OpenGlHelper.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, image, 0);
            if (OpenGlHelper
                    .glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER) != OpenGlHelper.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Cannot create the periodic table artwork");
            GL11.glDrawBuffer(OpenGlHelper.GL_COLOR_ATTACHMENT0);
            GL11.glViewport(0, 0, width, height);
            GL11.glColorMask(true, true, true, true);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_COLOR_LOGIC_OP);
            GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_FILL);
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            // A poster can first be drawn from inside a clipped GUI or an item render.
            for (int plane = 0; plane < 6; plane++)
                GL11.glDisable(GL11.GL_CLIP_PLANE0 + plane);
            int units = GL11.glGetInteger(GL13.GL_MAX_TEXTURE_UNITS);
            for (int unit = 0; unit < units; unit++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_TEXTURE_GEN_S);
                GL11.glDisable(GL11.GL_TEXTURE_GEN_T);
                GL11.glDisable(GL11.GL_TEXTURE_GEN_R);
                GL11.glDisable(GL11.GL_TEXTURE_GEN_Q);
            }
            PeriodicTableGraphics.activeTexture(GL13.GL_TEXTURE0);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glLoadIdentity();
            GL11.glOrtho(0, width, height, 0, -100, 100);
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glLoadIdentity();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glLoadIdentity();
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            if (base == 0) {
                PeriodicTableRenderer.draw(target, -1, -1, flash, CategoryFlash.PERIOD / 2, true);
            } else {
                // Both inputs use exactly the same pixel grid. Interpolate before lighting, with no depth test,
                // alpha-test cutoff, inherited blend equation or shader pass affecting the painting as a whole.
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDisable(GL11.GL_BLEND);
                PeriodicTableGraphics.bind(base);
                quad(0, 0, width, height, false, 0xFFFFFF, true, 1);
                GL11.glEnable(GL11.GL_BLEND);
                GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE,
                        GL11.GL_ONE_MINUS_SRC_ALPHA);
                PeriodicTableGraphics.bind(peak);
                quad(0, 0, width, height, false, 0xFFFFFF, true, amount);
            }
            PeriodicTableGraphics.bind(image);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        } catch (RuntimeException | Error failure) {
            if (image != 0 && reusable == 0)
                net.minecraft.client.renderer.GlStateManager.deleteTexture(image);
            throw failure;
        } finally {
            if (framebuffer != 0)
                OpenGlHelper.glDeleteFramebuffers(framebuffer);
        }
        return image;
    }

    private record Highlight(String category, int color) {
    }

    private static int highlightedTexture(CategoryFlash flash) {
        Highlight key = new Highlight(flash.category(), flash.targetColor());
        Integer cached = FLASH_TEXTURES.get(key);
        if (cached != null)
            return cached;
        CategoryFlash peak = CategoryFlash.peak(key.category(), key.color());
        int image = createTexture(layout, peak);
        if (FLASH_TEXTURES.size() == 4) {
            var iterator = FLASH_TEXTURES.values().iterator();
            net.minecraft.client.renderer.GlStateManager.deleteTexture(iterator.next());
            iterator.remove();
        }
        FLASH_TEXTURES.put(key, image);
        return image;
    }

    public static void drawBoard(float width, float height, boolean negativeFront) {
        drawBoard(width, height, negativeFront, null);
    }

    /** Uses the painting's own rasterized artwork for the pulse, including its normal filtering and lighting. */
    static void drawBoard(float width, float height, boolean negativeFront, CategoryFlash flash) {
        drawBoard(width, height, negativeFront, flash, null);
    }

    /** Item materials are configured independently of wall posters. */
    static void drawItemBoard(float width, float height) {
        drawBoard(width, height, false, null, null, true);
    }

    /** World lighting uses per-vertex lightmap coordinates while retaining shared, untinted artwork. */
    static void drawBoard(float width, float height, boolean negativeFront, CategoryFlash flash,
            PeriodicTableLighting lighting) {
        drawBoard(width, height, negativeFront, flash, lighting, false);
    }

    /** The chosen client material is applied before the provider's ordinary lighting and shadows. */
    private static void drawBoard(float width, float height, boolean negativeFront, CategoryFlash flash,
            PeriodicTableLighting lighting, boolean item) {
        int image = texture();
        if (image == 0)
            return;
        float amount = flash == null ? 0 : flash.amount(System.nanoTime());
        if (amount > 0)
            image = transition(image, highlightedTexture(flash), amount);
        float fittedWidth = fittedWidth(width, height), fittedHeight = fittedWidth / aspect();
        float left = -fittedWidth / 2, right = fittedWidth / 2;
        float bottom = -fittedHeight / 2, top = fittedHeight / 2;
        float border = Math.min(width, height) * .0125f;
        double brightness = PeriodicTableMaterials.brightness(item, DemonicaRenderScope.shaderPackName());
        int frameMaterial = surfaceColor(FRAME_COLOR, brightness), paperMaterial = surfaceColor(0xFFFFFF, brightness);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int cullFace = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
        boolean offset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float offsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float offsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        try (var artwork = ArtworkShader.open(lighting != null);
                var unlit = lighting != null && lighting.samplesRgb() ? PulsarLighting.unlit() : null) {
            // BSL's sharp printed plane is not temporally shifted, while its support wall is. A one-pixel,
            // slope-aware decal bias prevents the jittered wall from cutting through it at oblique angles.
            // Shadow geometry retains its ordinary position and depth state.
            if (lighting != null && DemonicaRenderScope.deferWorldArtwork()
                    && ArtworkPostProcessing.supports(DemonicaRenderScope.shaderPackName())) {
                GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                GL11.glPolygonOffset(-1, -1);
            }
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glCullFace(GL11.GL_BACK);
            // The frame is the same lit material pass as the paper. An untextured fallback shader has different
            // temporal/depth rules and makes their shared edge shimmer even while the printed interior is stable.
            PeriodicTableGraphics.bind(frameTexture());
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            worldSurface(true);
            litQuad(left - border, bottom - border, right + border, top + border, !negativeFront, 1, lighting,
                    frameMaterial);
            litQuad(left - border, bottom - border, right + border, bottom, negativeFront, 1, lighting, frameMaterial);
            litQuad(left - border, top, right + border, top + border, negativeFront, 1, lighting, frameMaterial);
            litQuad(left - border, bottom, left, top, negativeFront, 1, lighting, frameMaterial);
            litQuad(right, bottom, right + border, top, negativeFront, 1, lighting, frameMaterial);
            PeriodicTableGraphics.bind(image);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            worldSurface(true);
            litQuad(left, bottom, right, top, negativeFront, 1, lighting, paperMaterial);

        } finally {
            GL11.glPolygonOffset(offsetFactor, offsetUnits);
            if (offset)
                GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            else
                GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glCullFace(cullFace);
            if (cull)
                GL11.glEnable(GL11.GL_CULL_FACE);
            else
                GL11.glDisable(GL11.GL_CULL_FACE);
        }
    }

    /** One white texel lets solid frame strips share the paper's textured lighting and temporal mask. */
    private static int frameTexture() {
        if (frameTexture == 0) {
            frameTexture = GL11.glGenTextures();
            PeriodicTableGraphics.bind(frameTexture);
            var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
            pixel.putInt(-1).flip();
            int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            try {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
                        pixel);
            } finally {
                GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
            }
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        }
        return frameTexture;
    }

    /** A material multiplier reduces glare before lighting; it does not change shadows or the stored artwork. */
    private static int surfaceColor(int rgb, double brightness) {
        return (int) Math.round((rgb >>> 16 & 255) * brightness) << 16
                | (int) Math.round((rgb >>> 8 & 255) * brightness) << 8 | (int) Math.round((rgb & 255) * brightness);
    }

    /**
     * Returns the current layout instance.
     *
     * @return layout
     */
    static PeriodicTableLayout.Layout layout() {
        return layout;
    }

    /**
     * Calculates fitted width dimension for the periodic table board.
     *
     * @param width total width
     * @param height total height
     * @return fitted width value
     */
    static float fittedWidth(float width, float height) {
        return Math.min(width - .075f, (height - .075f) * aspect());
    }

    /**
     * Renders a hover outline highlight around a specific element on the board.
     *
     * @param width board width
     * @param height board height
     * @param element atomic number of the element to highlight
     */
    static void drawHover(float width, float height, int element) {
        if (layout == null || element < 0)
            return;
        float fitWidth = fittedWidth(width, height), fitHeight = fitWidth / aspect();
        GL11.glPushMatrix();
        try (var artwork = ArtworkShader.open()) {
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            worldSurface(false);
            // The wall-facing board's UV origin is bottom-left; layout coordinates start at the top.
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-2, -2);
            GL11.glNormal3f(0, 0, -1);
            GL11.glTranslatef(fitWidth / 2, fitHeight / 2, 0);
            GL11.glScalef(-fitWidth / layout.width(), -fitHeight / layout.height(), 1);
            PeriodicTableRenderer.hoverOutline(layout, element);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void quad(float left, float bottom, float right, float top, boolean negativeFront, int color) {
        quad(left, bottom, right, top, negativeFront, color, false);
    }

    private static void quad(float left, float bottom, float right, float top, boolean negativeFront, int color,
            boolean flipVertical) {
        quad(left, bottom, right, top, negativeFront, color, flipVertical, 1);
    }

    private static void quad(float left, float bottom, float right, float top, boolean negativeFront, int color,
            boolean flipVertical, float alpha) {
        if (negativeFront) {
            float mirror = -left;
            left = -right;
            right = mirror;
        }
        float normal = negativeFront ? -1 : 1;
        float first = negativeFront ? right : left, last = negativeFront ? left : right;
        var tessellator = Tessellator.getInstance();
        var buffer = tessellator.getBuffer();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
        float bottomV = flipVertical ? 1 : 0, topV = flipVertical ? 0 : 1;
        vertex(buffer, first, bottom, 0, bottomV, normal, color, alpha);
        vertex(buffer, last, bottom, 1, bottomV, normal, color, alpha);
        vertex(buffer, last, top, 1, topV, normal, color, alpha);
        vertex(buffer, first, top, 0, topV, normal, color, alpha);
        tessellator.draw();
    }

    /** A bounded surface grid lets nearby colored sources light different parts of a large poster. */
    private static void litQuad(float left, float bottom, float right, float top, boolean negativeFront, float alpha,
            PeriodicTableLighting lighting) {
        litQuad(left, bottom, right, top, negativeFront, alpha, lighting, 0xFFFFFF);
    }

    /** Frame strips and paper share the same world samples, while retaining their own material colors. */
    private static void litQuad(float left, float bottom, float right, float top, boolean negativeFront, float alpha,
            PeriodicTableLighting lighting, int material) {
        if (lighting == null) {
            quad(left, bottom, right, top, negativeFront, material, false, alpha);
            return;
        }
        // Lightmap and RGB gradients are nonlinear. Block-wide triangles make their interpolation visible along
        // shadow penumbras; quarter-block cells keep the field smooth without changing the printed texture.
        int columns = Math.clamp((int) Math.ceil((right - left) * 4), 1, 128);
        int rows = Math.clamp((int) Math.ceil((top - bottom) * 4), 1, 128);
        var tessellator = Tessellator.getInstance();
        var buffer = tessellator.getBuffer();
        int shade = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            buffer.begin(GL11.GL_QUADS, LIT_SURFACE);
            float first = negativeFront ? right : left, last = negativeFront ? left : right;
            float normal = negativeFront ? -1 : 1;
            for (int row = 0; row < rows; row++)
                for (int column = 0; column < columns; column++) {
                    float u0 = column / (float) columns, u1 = (column + 1) / (float) columns;
                    float v0 = row / (float) rows, v1 = (row + 1) / (float) rows;
                    float x0 = first + (last - first) * u0, x1 = first + (last - first) * u1;
                    float y0 = bottom + (top - bottom) * v0, y1 = bottom + (top - bottom) * v1;
                    litVertex(buffer, x0, y0, u0, v0, normal, material, alpha, lighting);
                    litVertex(buffer, x1, y0, u1, v0, normal, material, alpha, lighting);
                    litVertex(buffer, x1, y1, u1, v1, normal, material, alpha, lighting);
                    litVertex(buffer, x0, y1, u0, v1, normal, material, alpha, lighting);
                }
            tessellator.draw();
        } finally {
            GL11.glShadeModel(shade);
        }
    }

    /** Writes UV1 in Minecraft 1.12.2's short-component order, followed by material color and surface normal. */
    private static void litVertex(net.minecraft.client.renderer.BufferBuilder buffer, float x, float y, float u,
            float v, float normal, int material, float alpha, PeriodicTableLighting lighting) {
        int color = lighting.color(x, y, material), packed = lighting.light(x, y);
        buffer.pos(x, y, 0).tex(u, v).lightmap(packed >>> 16 & 0xffff, packed & 0xffff)
                .color(color >>> 16 & 255, color >>> 8 & 255, color & 255, Math.round(alpha * 255)).normal(0, 0, normal)
                .endVertex();
    }

    private static void vertex(net.minecraft.client.renderer.BufferBuilder buffer, float x, float y, float u, float v,
            float normal, int color, float alpha) {
        buffer.pos(x, y, 0).tex(u, v).color(color >>> 16 & 255, color >>> 8 & 255, color & 255, Math.round(alpha * 255))
                .normal(0, 0, normal).endVertex();
    }

    private static void worldSurface(boolean textured) {
        PeriodicTableGraphics.activeTexture(GL13.GL_TEXTURE1);
        boolean lightmap = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        PeriodicTableGraphics.activeTexture(GL13.GL_TEXTURE0);
        DemonicaRenderScope.worldSurface(textured, lightmap);
        ArtworkShader.apply();
    }
}
