package io.github.wurtzitane.avogadro.mixin.client;

import io.github.wurtzitane.avogadro.compat.jei.MoleculeCategory;

import net.minecraft.client.gui.GuiScreen;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import mezz.jei.gui.recipes.IRecipeGuiLogic;

/**
 * Fits HEI's native panel to molecule cards. HEI otherwise centers every category in a fixed 198-pixel panel, even when
 * its drawable is wider. Native initialization still places the navigation, search field, tabs and catalysts; ordinary
 * categories retain their original width. No ingredient overlay or mouse coordinates are replaced.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipesGui", remap = false)
public abstract class HeiRecipePanelMixin extends GuiScreen {
    /** Selected native category and page state. */
    @Shadow
    @Final
    private IRecipeGuiLogic logic;
    /** Width currently used by the native panel. */
    @Shadow
    private int xSize;
    /** Native initialization guard; category state can change before the screen is attached. */
    @Shadow
    private boolean init;

    /** Keeps the native nine-pixel inset on either side of the selected molecule drawable. */
    @Unique
    private int avogadro$panelWidth(int ordinaryWidth) {
        var category = logic.getSelectedRecipeCategory();
        return category != null && MoleculeCategory.UID.equals(category.getUid())
                ? Math.max(ordinaryWidth, category.getBackground().getWidth() + 18)
                : ordinaryWidth;
    }

    /** Changes only the native initialization constant; all dependent coordinates use the resulting width. */
    // Optional @Pseudo targets cannot be remapped by the annotation processor: name both development and runtime methods.
    @ModifyConstant(method = {"initGui", "func_73866_w_"}, constant = @Constant(intValue = 198))
    private int avogadro$width(int ordinaryWidth) {
        return avogadro$panelWidth(ordinaryWidth);
    }

    /**
     * Reinitializes native controls when switching between differently sized categories. The nested layout sees the
     * already updated width and proceeds normally. setWorldAndResolution clears the old button list before initGui,
     * avoiding duplicate navigation buttons on repeated category switches.
     */
    @Inject(method = "updateLayout", at = @At("HEAD"), cancellable = true)
    private void avogadro$resize(CallbackInfo callback) {
        if (init && mc != null && xSize != avogadro$panelWidth(198)) {
            setWorldAndResolution(mc, width, height);
            callback.cancel();
        }
    }
}
