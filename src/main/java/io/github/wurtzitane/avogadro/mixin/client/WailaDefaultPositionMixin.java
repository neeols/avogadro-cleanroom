package io.github.wurtzitane.avogadro.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Defaults new HWYLA configurations to the left; Forge retains any already-saved player position. */
@Pseudo
@Mixin(targets = "mcp.mobius.waila.api.impl.ConfigHandler", remap = false)
public abstract class WailaDefaultPositionMixin {
    /** Replaces only the horizontal default (5000 = centered), not the stored property or HUD scale. */
    @ModifyConstant(method = "loadDefaultConfig", constant = @Constant(intValue = 5000))
    private int avogadro$leftDefault(int centered) {
        return 0;
    }
}
