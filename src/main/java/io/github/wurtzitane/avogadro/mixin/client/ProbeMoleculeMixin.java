package io.github.wurtzitane.avogadro.mixin.client;

import java.util.Map;
import java.util.WeakHashMap;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.wurtzitane.avogadro.client.ProbeMoleculeReveal;
import io.github.wurtzitane.avogadro.compat.probe.ProbeHud;

import net.minecraft.util.math.BlockPos;

import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import mcjty.theoneprobe.api.IElement;
import mcjty.theoneprobe.api.IOverlayStyle;
import mcjty.theoneprobe.apiimpl.ProbeInfo;

/** Adds a client-only molecule before native measurement, leaving TOP:CE's animation and drawing intact. */
@Pseudo
@Mixin(targets = "mcjty.theoneprobe.rendering.OverlayRenderer", remap = false)
public abstract class ProbeMoleculeMixin {
    @Shadow
    private static Map<Pair<Integer, BlockPos>, Pair<Long, ProbeInfo>> cachedInfo;
    @Shadow
    private static float animatedBoxX;
    @Shadow
    private static float animatedBoxY;
    @Shadow
    private static float animatedBoxW;
    @Shadow
    private static float animatedBoxH;

    @Shadow
    private static float overlayFadeAlpha;

    // Weak keys follow TOP:CE's own cached reply lifetime. No target, world or callback is retained.
    @Unique
    private static final Map<ProbeInfo, IElement> avogadro$molecules = new WeakHashMap<>();
    @Unique
    private static long avogadro$generation = Long.MIN_VALUE;

    /** Keeps the outgoing model present while TOP:CE draws its last reply during closing. */
    @WrapMethod(method = "renderElements(Lmcjty/theoneprobe/apiimpl/ProbeInfo;Lmcjty/theoneprobe/api/IOverlayStyle;DDLmcjty/theoneprobe/api/IElement;Z)V")
    private static void avogadro$molecule(ProbeInfo info, IOverlayStyle style, double width, double height,
            IElement extra, boolean visible, Operation<Void> original) {
        long generation = io.github.wurtzitane.avogadro.client.WorldHudController.generation();
        if (generation != avogadro$generation) {
            avogadro$molecules.clear();
            avogadro$generation = generation;
        }
        IElement molecule = visible ? ProbeHud.element(info, cachedInfo) : avogadro$molecules.get(info);
        if (visible) {
            if (molecule == null)
                avogadro$molecules.remove(info);
            else
                avogadro$molecules.put(info, molecule);
        }
        if (molecule != null)
            info.element(molecule);
        try {
            original.call(info, style, width, height, extra, visible);
        } finally {
            if (molecule != null)
                info.removeElement(molecule);
            ProbeHud.finished();
        }
    }

    /** Borrows the host's current rectangle, without replacing its animation, border, text or item rendering. */
    @WrapOperation(method = "renderElements(Lmcjty/theoneprobe/apiimpl/ProbeInfo;Lmcjty/theoneprobe/api/IOverlayStyle;DDLmcjty/theoneprobe/api/IElement;Z)V", at = @At(value = "INVOKE", target = "Lmcjty/theoneprobe/rendering/ProbeInfoColumnLayout;render(II)V"))
    private static void avogadro$bounds(@Coerce Object layout, int x, int y, Operation<Void> original) {
        ProbeMoleculeReveal.within(animatedBoxX, animatedBoxY, animatedBoxW, animatedBoxH, overlayFadeAlpha,
                () -> original.call(layout, x, y));
    }
}
