package io.github.wurtzitane.avogadro.client;

import java.util.regex.Pattern;

/**
 * Optional in-memory adjustments for flat printed artwork in supported shader lighting functions. No pack files or
 * expressions are distributed. Every adjustment is conditional on a draw-owned uniform whose default is zero.
 */
public final class ArtworkShaderSources {
    private static final String UNIFORM = "avogadroArtworkSurface";
    private static final Pattern CENTER = Pattern.compile("\\bcenterPlayerPos\\b");
    private static final Pattern ASSIGNMENT = Pattern.compile("\\bplayerPosM\\s*=([^;]+);");
    private static final Pattern SAMPLE = Pattern.compile("\\btexture(?:2D)?\\s*\\(\\s*(\\w+)\\s*,\\s*texCoord\\s*\\)");

    private static final Pattern RGB_FIELD_CALL = Pattern.compile(
            "\\bpulsarSample\\(\\s*(?:worldPos|playerPos)\\s*,\\s*pulsarBlockData\\s*,\\s*pulsarSkyData\\s*\\)");

    private ArtworkShaderSources() {}

    /**
     * Carries the actual planar position through rasterization, independently of temporal jitter and depth bias.
     *
     * @param source transformed attribute vertex source, or null
     * @return paired vertex source, or unchanged input when the required matrix/attribute inputs are absent
     */
    public static String vertex(String source) {
        if (source == null || source.contains("avogadroArtworkPosition") || !source.contains("iris_Vertex")
                || !source.contains("iris_ModelViewMatrix") || !source.contains("iris_NormalMatrix")
                || !source.contains("iris_Normal"))
            return source;
        var main = Pattern.compile("\\bvoid\\s+main\\s*\\(").matcher(source);
        if (!main.find())
            return source;
        String result = source.substring(0, main.start()) + "void avogadroOriginalMain(" + source.substring(main.end());
        boolean inverse = Pattern.compile("\\buniform\\s+mat4\\s+[^;]*\\bgbufferModelViewInverse\\b").matcher(source)
                .find();
        var prefix = Pattern.compile("(?m)^\\s*#(?:version|extension)[^\\r\\n]*").matcher(result);
        int position = 0;
        while (prefix.find())
            position = prefix.end();
        result = result.substring(0, position) + "\n" + (inverse ? "" : "uniform mat4 gbufferModelViewInverse;\n")
                + "out vec3 avogadroArtworkPosition;\nout vec3 avogadroArtworkNormal;\n" + result.substring(position);
        return result + "\nvoid main() { avogadroOriginalMain();\n"
                + " avogadroArtworkPosition = (gbufferModelViewInverse * iris_ModelViewMatrix * iris_Vertex).xyz;\n"
                + " avogadroArtworkNormal = normalize(mat3(gbufferModelViewInverse) * iris_NormalMatrix * iris_Normal);\n}\n";
    }

    /**
     * Keeps entity lighting intact while removing block-center shadow displacement and synthetic surface relief for
     * artwork. Near, magnified lettering samples exact source texels; minification retains the existing mip/anisotropic
     * filter. Unrecognized programs are returned unchanged. This pure operation is safe during parallel compilation.
     *
     * @param source transformed fragment source, or null
     * @return adjusted source, or the original when no supported entity program was recognized
     */
    public static String fragment(String source) {
        return fragment(source, false);
    }

    /**
     * Applies the fragment corrections with optional perspective-correct planar coordinates from {@link #vertex}.
     *
     * @param source transformed fragment source, or null
     * @param plane whether the paired vertex stage carries artwork position and normal; false with intermediate stages
     * @return corrected source, or unchanged input for unrecognized programs
     */
    public static String fragment(String source, boolean plane) {
        if (source == null || source.contains("avogadroArtworkSample"))
            return source;
        boolean complementary = source.contains("centerPlayerPos") && source.contains("entityId")
                && source.contains("DoLighting") && source.contains("noSmoothLighting");
        boolean bsl = source.contains("entityMask") && source.contains("GetLighting")
                && source.contains("lightningBolt");
        if (!complementary && !bsl)
            return source;
        String result = source;
        if (plane) {
            // Lighting uses the real surface, never biased depth-buffer reconstruction. The shadow receiver follows
            // the view ray to the support plane, so its screen-space edge joins the surrounding wall without a step.
            result = result.replaceAll(
                    "(vec3\\s+(?:worldPos|playerPos)\\s*=)\\s*((?:ToWorld|ViewToPlayer)\\s*\\(\\s*viewPos\\s*\\))\\s*;",
                    "$1 (" + UNIFORM + " != 0 ? avogadroArtworkPosition : $2);");
            result = result.replaceAll("\\bGetShadow\\s*\\(\\s*worldPos\\s*,",
                    "GetShadow(avogadroShadowReceiver(worldPos),");
            result = result.replaceAll("(vec3\\s+playerPosM\\s*=)\\s*playerPos\\s*;",
                    "$1 avogadroShadowReceiver(playerPos);");
        }
        boolean smoothRgb = false;
        if (plane && result.contains("bool pulsarReadCell(")) {
            var calls = RGB_FIELD_CALL.matcher(result);
            if (calls.find()) {
                smoothRgb = true;
                result = calls.replaceAll(match -> match.group().replace("pulsarSample", "avogadroSamplePosterLight"));
            }
        }
        if (complementary) {
            // A block-center pull introduces a discontinuity at every cell boundary on a large planar painting.
            var assignments = ASSIGNMENT.matcher(result);
            result = assignments.replaceAll(match -> "playerPosM = "
                    + CENTER.matcher(match.group(1)).replaceAll("(" + UNIFORM + " != 0 ? playerPosM : centerPlayerPos)")
                    + ";");
            result = result.replaceAll("\\bnoGeneratedNormals\\s*=\\s*false\\b",
                    "noGeneratedNormals = (" + UNIFORM + " != 0)");
            result = result.replaceAll("\\bCoatTextures\\s*\\(([^;{}]+)\\);",
                    "if (" + UNIFORM + " == 0) CoatTextures($1);");
        }
        // Only the main artwork lookup uses texCoord directly. Noise, lightmaps and shadow samplers are untouched.
        result = SAMPLE.matcher(result).replaceAll("avogadroArtworkSample($1, texCoord)");
        // A source-stage mask may declare this later in the file. GLSL globals must precede their first use.
        result = result.replaceAll("\\buniform\\s+int\\s+" + UNIFORM + "\\s*;", "");
        String declarations = "\nuniform int " + UNIFORM + ";\n"
                + (plane ? "in vec3 avogadroArtworkPosition;\nin vec3 avogadroArtworkNormal;\n" : "")
                + (plane
                        ? "vec3 avogadroShadowReceiver(vec3 position) {\n"
                                + " float facing = dot(position, normalize(avogadroArtworkNormal));\n" + " if ("
                                + UNIFORM + " == 1 && facing < -0.0001) return position * (1.0 - "
                                + Float.toString(PeriodicTableArtwork.WALL_OFFSET + 1f / 32f) + " / facing);\n"
                                + " return position;\n}\n"
                        : "")
                + (smoothRgb
                        ? "bool avogadroSamplePosterLight(vec3 position, out vec4 blockLight, out vec4 skyLight);\n"
                        : "")
                + "vec4 avogadroArtworkSample(sampler2D image, vec2 uv) {\n"
                + "  vec2 size = vec2(textureSize(image, 0));\n"
                + "  vec2 dx = dFdx(uv) * size, dy = dFdy(uv) * size;\n" + "  if (" + UNIFORM
                + " != 0 && max(dot(dx, dx), dot(dy, dy)) <= 1.0)\n"
                + "    return texelFetch(image, clamp(ivec2(floor(uv * size)), ivec2(0), ivec2(size) - 1), 0);\n"
                + "  return texture(image, uv);\n}\n";
        // GLSL requires version and extension directives before declarations.
        var prefix = Pattern.compile("(?m)^\\s*#(?:version|extension)[^\\r\\n]*").matcher(result);
        int insertion = 0;
        while (prefix.find())
            insertion = prefix.end();
        return result.substring(0, insertion) + declarations + result.substring(insertion)
                + (smoothRgb ? posterLightSampler() : "");
    }

    /** Interpolates the exposed layer of the installed light field using block centers. */
    private static String posterLightSampler() {
        return """

                bool avogadroSamplePosterLight(vec3 position, out vec4 blockLight, out vec4 skyLight) {
                    if (avogadroArtworkSurface != 1 || pulsarLightEnabled == 0)
                        return pulsarSample(position, blockLight, skyLight);

                    vec3 normal = normalize(avogadroArtworkNormal);
                    bool alongX = abs(normal.z) > 0.5;
                    vec3 cameraFraction = vec3(pulsarCameraFractX, pulsarCameraFractY, pulsarCameraFractZ);
                    // Choose the air block at the front of the poster. Blend only along the face.
                    vec3 face = avogadroArtworkPosition + cameraFraction + normal * 0.25;
                    vec2 centers = vec2(alongX ? face.x : face.z, face.y) - vec2(0.5);
                    ivec2 base = ivec2(floor(centers));
                    vec2 part = fract(centers);
                    int depth = int(floor(alongX ? face.z : face.x));
                    ivec3 origin = ivec3(pulsarCameraBlockX, pulsarCameraBlockY, pulsarCameraBlockZ);

                    blockLight = vec4(0.0);
                    skyLight = vec4(0.0);
                    float total = 0.0;
                    for (int h = 0; h < 2; ++h) for (int y = 0; y < 2; ++y) {
                        ivec3 cell = alongX ? ivec3(base.x + h, base.y + y, depth)
                                            : ivec3(depth, base.y + y, base.x + h);
                        vec4 blockSample, skySample;
                        if (pulsarReadCell(origin + cell, blockSample, skySample)) {
                            float weight = (h == 0 ? 1.0 - part.x : part.x) * (y == 0 ? 1.0 - part.y : part.y);
                            // An adjacent level-15 emitter is the direct source at the mounted surface.
                            // Keep its hue even when the air sample also contains light from distant blocks.
                            ivec3 inward = ivec3(round(normal));
                            vec4 backingBlock, backingSky;
                            if (pulsarReadCell(origin + cell - inward, backingBlock, backingSky)
                                    && pulsarPeak(backingBlock.rgb) >= 15.0) {
                                blockSample.rgb = backingBlock.rgb * (pulsarPeak(blockSample.rgb) / 15.0);
                            }
                            blockLight += weight * blockSample;
                            skyLight += weight * skySample;
                            total += weight;
                        }
                    }
                    if (total <= 0.0)
                        return pulsarSample(position, blockLight, skyLight);
                    blockLight /= total;
                    skyLight /= total;
                    return true;
                }
                """;
    }
}
