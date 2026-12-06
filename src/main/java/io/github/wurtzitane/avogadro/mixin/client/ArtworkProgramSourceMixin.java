package io.github.wurtzitane.avogadro.mixin.client;

import io.github.wurtzitane.avogadro.client.ArtworkPostProcessing;
import io.github.wurtzitane.avogadro.client.compat.DemonicaRenderScope;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Adjusts BSL sources before its framebuffer layout is parsed; source files on disk remain untouched. */
@Pseudo
@Mixin(targets = "net.coderbot.iris.shaderpack.ProgramSource", remap = false)
public abstract class ArtworkProgramSourceMixin {
    /** The second String constructor argument is the vertex stage; the first is the program name. */
    @ModifyVariable(method = "<init>(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/coderbot/iris/shaderpack/ProgramSet;Lnet/coderbot/iris/shaderpack/ShaderProperties;Lnet/coderbot/iris/gl/blending/BlendModeOverride;)V", at = @At("HEAD"), argsOnly = true, ordinal = 1, remap = false)
    private static String avogadro$vertex(String source, String program) {
        return bsl() ? ArtworkPostProcessing.vertex(source, avogadro$hand(program)) : source;
    }

    /** The sixth String argument is the fragment stage, including its draw-buffer directives. */
    @ModifyVariable(method = "<init>(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/coderbot/iris/shaderpack/ProgramSet;Lnet/coderbot/iris/shaderpack/ShaderProperties;Lnet/coderbot/iris/gl/blending/BlendModeOverride;)V", at = @At("HEAD"), argsOnly = true, ordinal = 5, remap = false)
    private static String avogadro$fragment(String source, String program) {
        return bsl() ? ArtworkPostProcessing.fragment(source, avogadro$hand(program)) : source;
    }

    @Unique
    private static boolean avogadro$hand(String program) {
        return "gbuffers_hand".equals(program) || "gbuffers_hand_water".equals(program);
    }

    /** Limits BSL's mask convention to BSL, even if another pack uses similarly named utility functions. */
    private static boolean bsl() {
        return ArtworkPostProcessing.supports(DemonicaRenderScope.shaderPackName());
    }
}
