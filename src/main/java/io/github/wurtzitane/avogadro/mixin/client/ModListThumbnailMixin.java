package io.github.wurtzitane.avogadro.mixin.client;

import com.cleanroommc.client.modlist.data.IModData;
import com.cleanroommc.client.modlist.screen.ModListScreen;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.TextFormatting;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives Avogadro's Mod Options banner the a soft warm-white background. */
@Pseudo
@Mixin(targets = "com.cleanroommc.client.modlist.screen.ModListScreen", remap = false)
public abstract class ModListThumbnailMixin extends GuiScreen {
    @Shadow
    private IModData selectedModData;

    /** Replaces only Avogadro's header artwork, retaining the host layout and controls. */
    @Inject(method = "drawBackground(III)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void avogadro$whiteBackground(int width, int left, int top, CallbackInfo callback) {
        if (selectedModData != null && "avogadro".equals(selectedModData.getModId())) {
            drawRect(left, top, left + width, top + Math.clamp(height / 3, 128, 180), 0xffeae9e5);
            callback.cancel();
        }
    }

    /** Uses flat ink for the two header labels, without changing other mods' text. */
    @WrapOperation(method = "drawModInfo", at = @At(value = "INVOKE", target = "Lcom/cleanroommc/client/modlist/screen/ModListScreen;drawString(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;III)V"), require = 0)
    private void avogadro$headerText(ModListScreen screen, FontRenderer font, String text, int x, int y, int color,
            Operation<Void> original) {
        if (selectedModData != null && "avogadro".equals(selectedModData.getModId()))
            font.drawString(TextFormatting.getTextWithoutFormattingCodes(text), x, y, 0x333333, false);
        else
            original.call(screen, font, text, x, y, color);
    }

    @WrapOperation(method = "drawModInfo", at = @At(value = "INVOKE", target = "Lcom/cleanroommc/client/modlist/screen/ModListScreen;func_73731_b(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;III)V"), require = 0)
    private void avogadro$productionHeaderText(ModListScreen screen, FontRenderer font, String text, int x, int y,
            int color, Operation<Void> original) {
        avogadro$headerText(screen, font, text, x, y, color, original);
    }

    /** Version labels use the same flat ink as the title; other metadata keeps the host's normal styling. */
    @WrapOperation(method = "drawStringWithLabel", at = @At(value = "INVOKE", target = "Lcom/cleanroommc/client/modlist/screen/ModListScreen;drawString(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;III)V"), require = 0)
    private void avogadro$versionText(ModListScreen screen, FontRenderer font, String text, int x, int y, int color,
            Operation<Void> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 0) String format) {
        if (format.equals("cleanroom.gui.version") || format.equals("cleanroom.gui.inner_version"))
            avogadro$headerText(screen, font, text, x, y, color, original);
        else
            original.call(screen, font, text, x, y, color);
    }

    @WrapOperation(method = "drawStringWithLabel", at = @At(value = "INVOKE", target = "Lcom/cleanroommc/client/modlist/screen/ModListScreen;func_73731_b(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;III)V"), require = 0)
    private void avogadro$productionVersionText(ModListScreen screen, FontRenderer font, String text, int x, int y,
            int color, Operation<Void> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 0) String format) {
        avogadro$versionText(screen, font, text, x, y, color, original, format);
    }
}
