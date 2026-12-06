package io.github.wurtzitane.avogadro.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import io.github.wurtzitane.avogadro.Config;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Applies the TOP:CE header preference to the native HUD. */
@Pseudo
@Mixin(targets = "mcjty.theoneprobe.rendering.ProbeInfoColumnLayout", remap = false)
public abstract class ProbeColumnLayoutMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", target = "Lmcjty/theoneprobe/rendering/ProbeInfoColumnLayout;centerFirstHeader:Z"))
    private boolean avogadro$leftHeader(boolean centered) {
        return centered && Config.TOPCE_CENTER_HEADERS.get();
    }

}
