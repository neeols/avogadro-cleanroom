package io.github.wurtzitane.avogadro.mixin.client;

import java.util.Set;

import io.github.wurtzitane.avogadro.compat.jei.OwnedHeiState;
import io.github.wurtzitane.avogadro.item.MoleculeItems;

import net.minecraft.item.ItemStack;
import net.minecraft.util.*;

import org.spongepowered.asm.mixin.*;

import mezz.jei.api.search.ISearchIndexBuilderFactory;
import mezz.jei.gui.ingredients.IIngredientListElement;
import mezz.jei.ingredients.IngredientFilter;
import mezz.jei.search.*;

/** Rebuilds search indexes when a molecule ID keeps its identity but changes its display name. */
@Mixin(value = IngredientFilter.class, remap = false)
public abstract class HeiIngredientFilterMixin implements OwnedHeiState {
    /** Search implementation selected by HEI. */
    @Shadow
    private IElementSearch elementSearch;
    /** Existing search builder, including user search settings. */
    @Shadow
    @Final
    private ISearchIndexBuilderFactory searchIndexBuilderFactory;
    /** Invalidates cached ingredient lists. */
    @Shadow
    public abstract void invalidateCache();

    /** Refreshes blacklist visibility after rebuilding. */
    @Shadow
    public abstract void updateHidden();

    /** {@inheritDoc} */
    @Override
    public void purgeMolecules(Set<ResourceLocation> ids) {
        NonNullList<IIngredientListElement> retained = NonNullList.create();
        for (var element : elementSearch.getAllIngredients()) {
            if (element.getIngredient() instanceof ItemStack stack && stack.getItem() == MoleculeItems.MODEL
                    && ids.contains(MoleculeItems.id(stack)))
                continue;
            retained.add(element);
        }
        elementSearch = mezz.jei.config.Config.isUltraLowMemoryMode()
                ? new ElementSearchLowMem()
                : new ElementSearch(searchIndexBuilderFactory);
        elementSearch.addAll(retained);
        if (elementSearch instanceof ElementSearch indexed)
            indexed.block();
        invalidateCache();
        updateHidden();
    }
}
