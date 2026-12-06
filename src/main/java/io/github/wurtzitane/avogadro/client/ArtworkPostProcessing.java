package io.github.wurtzitane.avogadro.client;

import java.util.regex.Pattern;

/**
 * Keeps BSL's lit printed surfaces readable through its later screen filters. A reserved value in BSL's existing
 * entity-mask channel identifies only artwork pixels; all other pixels retain the original post-processing. Sources are
 * adjusted before render-target directives are read, so an added mask output has a real framebuffer attachment.
 */
public final class ArtworkPostProcessing {
    private static final String UNIFORM = "avogadroArtworkSurface";
    private static final String PIXEL = "avogadroPrintedPixel";
    private static final Pattern VERSION = Pattern.compile("(?<![0-9.])10\\.1\\.8(?=\\.zip$|$|[ _-])");
    private static final Pattern DRAW_BUFFERS = Pattern.compile("/\\*\\s*DRAWBUFFERS\\s*:\\s*([0-9]+)\\s*\\*/");

    private ArtworkPostProcessing() {}

    /**
     * Identifies the BSL version whose mask layout is supported by this adapter.
     *
     * @param name selected shader ZIP or folder name
     * @return whether its per-pixel artwork path is supported
     */
    public static boolean supports(String name) {
        String normalized = name.toLowerCase(java.util.Locale.ROOT);
        return normalized.startsWith("bsl") && VERSION.matcher(normalized).find();
    }

    /**
     * Prevents a printed plane from receiving temporal camera jitter; its fragment position is adjusted consistently.
     *
     * @param source expanded BSL vertex source, or null
     * @return source with a draw-scoped jitter exclusion, or the unchanged input
     */
    public static String vertex(String source) {
        return vertex(source, false);
    }

    /** Applies the same temporal correction to an artwork item in BSL's hand program. */
    public static String vertex(String source, boolean hand) {
        if (source == null || !source.contains("sunRotationData") || (!hand && !source.contains("entityId"))
                || !source.contains("TAAJitter") || source.contains(UNIFORM))
            return source;
        String result = source.replaceAll("gl_Position\\.xy\\s*=\\s*TAAJitter\\(([^;{}]+)\\);",
                "if (" + UNIFORM + " == 0) gl_Position.xy = TAAJitter($1);");
        return result.equals(source) ? source : declarations(result, "uniform int " + UNIFORM + ";\n");
    }

    /**
     * Adds the artwork mask to BSL entity programs and honors it in TAA, FXAA and bloom. Lighting, shadows, exposure
     * and color grading remain in the normal pipeline. Call only for the selected BSL pack, before compilation.
     *
     * @param source expanded BSL fragment source, or null
     * @return adjusted source, or the unchanged input when no supported operation was found
     */
    public static String fragment(String source) {
        return fragment(source, false);
    }

    /** Marks the pixels of a BSL hand program or adjusts the recognized entity and post-processing programs. */
    public static String fragment(String source, boolean hand) {
        if (source == null || source.contains(PIXEL) || source.contains("avogadroPrintedMask"))
            return source;
        if (source.contains("GetLighting")
                && (hand || source.contains("entityMask") && source.contains("lightningBolt"))) {
            return surfaceFragment(source);
        }
        String result = source;
        if (source.contains("textureCatmullRom") && source.contains("TemporalAA") && source.contains("tempData")) {
            // Keep valid color history for neighboring world pixels. Empty history makes an entire border row
            // restart its blur whenever temporal reprojection crosses the printed plane.
            result = result.replaceAll("(vec4\\s+TemporalAA\\s*\\([^{}]+\\)\\s*\\{)",
                    "$1\n if (" + PIXEL + "(texCoord)) return vec4(tempData, color);\n");
        }
        // BSL's two-frame mode also shifts the input lookup before TemporalAA is called.
        // The printed surface skips temporal vertex displacement, so its input must use the same pixel center.
        if (source.contains("TemporalAA"))
            result = result.replaceAll(
                    "newTexCoord\\s*\\+=\\s*offset\\s*/\\s*vec2\\(\\s*viewWidth\\s*,\\s*viewHeight\\s*\\)\\s*;",
                    "if (!" + PIXEL + "(texCoord)) newTexCoord += offset / vec2(viewWidth, viewHeight);");
        if (source.contains("GetBloomTile"))
            result = result.replaceAll("\\bBloom\\s*\\(\\s*color\\s*,\\s*newTexCoord\\s*\\)\\s*;",
                    "if (!" + PIXEL + "(newTexCoord)) Bloom(color, newTexCoord);");
        if (source.contains("FXAA311"))
            result = result.replaceAll("\\bcolor\\s*=\\s*FXAA311\\s*\\(\\s*color\\s*\\)\\s*;",
                    "if (!" + PIXEL + "(texCoord)) color = FXAA311(color);");
        if (result.equals(source))
            return source;
        // Move an existing declaration before the helper rather than referring to a later GLSL global.
        result = result.replaceAll("\\buniform\\s+sampler2D\\s+colortex3\\s*;", "");
        return declarations(result, "uniform sampler2D colortex3;\n" + "bool " + PIXEL
                + "(vec2 uv) { float tag = texture2D(colortex3, uv).b; return tag > 0.86 && tag < 0.89; }\n");
    }

    private static String surfaceFragment(String source) {
        var directives = DRAW_BUFFERS.matcher(source).results().toList();
        if (directives.isEmpty())
            return source;
        var result = new StringBuilder(source.length());
        result.append(source, 0, directives.getFirst().start());
        // BSL selects different attachments for colored lighting, specular materials, and selective AA.
        for (int index = 0; index < directives.size(); index++) {
            var directive = directives.get(index);
            int next = index + 1 == directives.size() ? source.length() : directives.get(index + 1).start();
            String targets = directive.group(1);
            int maskIndex = targets.indexOf('3');
            if (maskIndex < 0) {
                result.append("/* DRAWBUFFERS:").append(targets).append("3 */\n").append("gl_FragData[")
                        .append(targets.length()).append("] = vec4(0.0, 0.0, ").append(UNIFORM)
                        .append(" == 0 ? 0.0 : 0.875, 1.0);\n").append(source, directive.end(), next);
            } else {
                String target = "gl_FragData[" + maskIndex + "]";
                String body = source.substring(directive.end(), next);
                var write = Pattern.compile(Pattern.quote(target) + "\\s*=[^;{}]+;").matcher(body);
                if (!write.find())
                    return source;
                result.append(directive.group()).append(body, 0, write.end()).append("\nif (").append(UNIFORM)
                        .append(" != 0) ").append(target).append(".b = 0.875;\n")
                        .append(body, write.end(), body.length());
            }
        }
        var positions = Pattern.compile("(vec3\\s+viewPos\\s*=)\\s*([^;{}]+);").matcher(result);
        String corrected = positions.replaceAll(match -> match.group(2).contains("TAAJitter")
                ? match.group(1) + " (" + UNIFORM + " != 0 ? ToNDC(screenPos) : " + match.group(2) + ");"
                : match.group());
        return declarations(corrected, "uniform int " + UNIFORM + ";\n// avogadroPrintedMask\n");
    }

    /** Keeps GLSL's version and extension directives before added declarations. */
    private static String declarations(String source, String declarations) {
        var prefix = Pattern.compile("(?m)^\\s*#(?:version|extension)[^\\r\\n]*").matcher(source);
        int position = 0;
        while (prefix.find())
            position = prefix.end();
        return source.substring(0, position) + "\n" + declarations + source.substring(position);
    }
}
