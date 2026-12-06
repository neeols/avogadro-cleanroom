package io.github.wurtzitane.avogadro.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

/** Shared measured text for molecule labels; native item and HUD text remains with its owner. */
public final class MoleculeText {

    /** Vertical spacing gap distance between text groups. */
    public static final float GROUP_GAP = 2f;

    /**
     * A glyph and its offset and scale within a measured formula.
     *
     * @param text glyph string content
     * @param subscript whether the glyph is rendered as a subscript
     * @param left left offset position
     * @param top top offset position
     * @param scale scale factor applied to the glyph
     */
    public record Glyph(String text, boolean subscript, float left, float top, float scale) {
    }

    /**
     * A measured line of positioned glyphs, ready to draw without laying it out again.
     *
     * @param glyphs list of component glyphs
     * @param width total line width
     * @param height total line height
     */
    public record Line(List<Glyph> glyphs, float width, float height) {

        /** Copies the glyph list so later changes to the caller's list cannot alter this line. */
        public Line {
            glyphs = List.copyOf(glyphs);
        }

        /**
         * Measures the visible ink at the same aligned scale used by {@link #draw}. Blank font spacing and the final
         * glyph's advance are excluded; chemical scripts retain their own baseline. Custom fonts use their declared
         * line bounds.
         *
         * @param font font used to render this line
         * @param left drawing origin X
         * @param top drawing origin Y
         * @param scale requested text scale
         * @return visible GUI bounds, aligned to the framebuffer when available
         */
        public java.awt.geom.Rectangle2D.Float inkBounds(FontRenderer font, float left, float top, float scale) {
            font = PixelFont.wrap(font);
            PixelGrid grid = PixelGrid.capture();
            if (font == PixelFont.renderer())
                scale = pixelAlignedScale(scale);
            java.awt.geom.Rectangle2D.Float result = null;
            for (Glyph glyph : glyphs) {
                float factor = scale * glyph.scale();
                var bounds = PixelFont.inkBounds(font, glyph.text(), grid == null ? 0 : grid.scale() * factor);
                if (bounds.isEmpty())
                    continue;
                bounds.setRect(left + (glyph.left() + bounds.x * glyph.scale()) * scale,
                        top + (glyph.top() + bounds.y * glyph.scale()) * scale, bounds.width * factor,
                        bounds.height * factor);
                if (result == null)
                    result = bounds;
                else
                    java.awt.geom.Rectangle2D.union(result, bounds, result);
            }
            if (result == null)
                return new java.awt.geom.Rectangle2D.Float(left, top, 0, 0);
            if (grid != null) {
                float right = grid.snapX(result.x + result.width), bottom = grid.snapY(result.y + result.height);
                result.x = grid.snapX(result.x);
                result.y = grid.snapY(result.y);
                result.width = right - result.x;
                result.height = bottom - result.y;
            }
            return result;
        }

        /**
         * Renders the text line using the specified font renderer and drawing parameters.
         *
         * @param font font used to measure or draw the text
         * @param left left render coordinate
         * @param top top render coordinate
         * @param scale global scale factor
         * @param color text color value
         */
        public void draw(FontRenderer font, float left, float top, float scale, int color) {
            font = PixelFont.wrap(font);
            if (font == PixelFont.renderer())
                scale = pixelAlignedScale(scale);
            for (Glyph glyph : glyphs) {
                GL11.glPushMatrix();
                try {
                    GL11.glTranslatef(left + glyph.left() * scale, top + glyph.top() * scale, 0);
                    GL11.glScalef(scale * glyph.scale(), scale * glyph.scale(), 1);
                    font.drawString(glyph.text(), 0, 0, color);
                } finally {
                    GL11.glPopMatrix();
                }
            }
        }
    }

    private MoleculeText() {}

    /**
     * Fits a pixel-font label to whole framebuffer pixels, keeping at least one pixel per authored font cell.
     *
     * <p>
     * Call on the render thread with the label's parent transform active. Use the returned scale for centering as well
     * as drawing. Custom item-font renderers keep their own scaling behavior.
     *
     * @param requested requested GUI scale
     * @return a whole-pixel scale, or the requested scale when the transform has no uniform pixel grid
     */
    public static float pixelAlignedScale(float requested) {
        return pixelAlignedScale(requested, PixelFont.physicalScale());
    }

    /**
     * Computes the scale without reading graphics state.
     *
     * @param requested requested label scale
     * @param physical framebuffer pixels per parent GUI unit; zero means an unsupported transform
     * @return scale whose font cells map to whole framebuffer pixels
     */
    static float pixelAlignedScale(float requested, float physical) {
        return physical > 0 ? Math.max(1, (float) Math.floor(requested * physical + .0001f)) / physical : requested;
    }

    /**
     * Creates a plain single-glyph text line from standard string content.
     *
     * @param text string content
     * @param measure measurement function for string width
     * @param fontHeight font height in pixels
     * @return constructed {@link Line}
     */
    public static Line plain(String text, ToIntFunction<String> measure, int fontHeight) {
        return new Line(List.of(new Glyph(text, false, 0, 0, 1)), measure.applyAsInt(text), fontHeight);
    }

    /** Use the same Unicode chemical typography as native tooltips, honoring resource-pack fonts. */
    public static Line formula(String text, ToIntFunction<String> measure, int fontHeight) {
        return plain(io.github.wurtzitane.avogadro.api.ChemicalFormula.display(text), measure, fontHeight);
    }

    /** Two compact lines, with an ellipsis only when the remaining name still does not fit. */
    public static List<String> wrap(String text, float available, ToIntFunction<String> measure) {
        List<String> complete = wrapComplete(text, available, measure, false);
        if (complete.size() <= 2)
            return complete;
        String last = complete.get(1);
        while (!last.isEmpty() && measure.applyAsInt(last + "...") > available)
            last = last.substring(0, last.offsetByCodePoints(last.length(), -1));
        return List.of(complete.getFirst(), last + "...");
    }

    /**
     * Wraps complete text without ellipses or a line-count limit. Words are preferred for names; formulas prefer
     * element/group boundaries. An overlong word or token is split only at Unicode code-point boundaries, so no
     * surrogate pair is lost. A single glyph wider than the available width occupies its own line.
     *
     * @param text complete display text (formulas should already use {@code ChemicalFormula.display})
     * @param available line width before drawing scale
     * @param measure native font measurement
     * @param formula whether to retain formula whitespace and prefer chemical token boundaries
     * @return immutable complete lines; empty text yields no rows
     */
    public static List<String> wrapComplete(String text, float available, ToIntFunction<String> measure,
            boolean formula) {
        if (!(available > 0) || !Float.isFinite(available))
            throw new IllegalArgumentException("Line width must be finite and positive");
        List<String> lines = new ArrayList<>();
        int start = 0;
        String formatting = "";
        while (start < text.length()) {
            int end = start, preferred = -1;
            while (end < text.length()) {
                int cp = text.codePointAt(end), next = end + Character.charCount(cp);
                if (cp == '§' && next < text.length()) {
                    end = next + Character.charCount(text.codePointAt(next));
                    continue;
                }
                if (cp == '\n')
                    break;
                if (end > start && measure.applyAsInt(formatting + text.substring(start, next)) > available)
                    break;
                if (end > start && (formula
                        ? cp >= 'A' && cp <= 'Z' || cp == '(' || cp == '[' || cp == '·'
                        : Character.isWhitespace(cp) || cp == '-'))
                    preferred = formula || Character.isWhitespace(cp) ? end : next;
                end = next;
            }
            if (end < text.length() && text.charAt(end) != '\n' && preferred > start)
                end = preferred;
            String line = formatting + text.substring(start, end);
            lines.add(formula ? line : line.stripTrailing());
            formatting = net.minecraft.client.gui.FontRenderer.getFormatFromString(line);
            start = end;
            if (start < text.length() && text.charAt(start) == '\n')
                start++;
            if (!formula)
                while (start < text.length() && Character.isWhitespace(text.codePointAt(start)))
                    start += Character.charCount(text.codePointAt(start));
        }
        return List.copyOf(lines);
    }
}
