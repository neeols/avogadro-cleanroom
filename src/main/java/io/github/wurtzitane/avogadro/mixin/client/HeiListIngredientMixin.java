package io.github.wurtzitane.avogadro.mixin.client;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import io.github.wurtzitane.avogadro.client.MoleculeTooltips;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import mezz.jei.bookmarks.BookmarkItem;
import mezz.jei.gui.ingredients.IIngredientListElement;

/** The same renderer serves the ingredient list and bookmarks. */
@Pseudo
@Mixin(targets = "mezz.jei.render.IngredientRenderer", remap = false)
public abstract class HeiListIngredientMixin {

    @Shadow
    @Final
    protected IIngredientListElement<?> element;

    /**
     * Wraps ingredient tooltip rendering to bind unwrapped bookmark ingredients for molecule tooltips.
     *
     * @param minecraft Minecraft client
     * @param x render X coordinate
     * @param y render Y coordinate
     * @param extraLines additional tooltip lines
     * @param original original operation invocation
     */
    @WrapMethod(method = "drawTooltip(Lnet/minecraft/client/Minecraft;IILjava/util/List;)V")
    private void avogadro$ingredient(Minecraft minecraft, int x, int y, List<String> extraLines,
            Operation<Void> original) {
        Object displayed = BookmarkItem.unwrap(element.getIngredient());
        MoleculeTooltips.withIngredient(displayed, () -> original.call(minecraft, x, y, extraLines));
    }
}
