package io.github.wurtzitane.avogadro.mixin.client;

import java.util.*;

import io.github.wurtzitane.avogadro.compat.jei.*;

import org.spongepowered.asm.mixin.*;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import mezz.jei.api.recipe.*;
import mezz.jei.collect.*;
import mezz.jei.recipes.*;

/** Releases obsolete molecule definitions instead of accumulating hidden wrappers forever. */
@Mixin(value = RecipeRegistry.class, remap = false)
public abstract class HeiRecipeRegistryMixin implements OwnedHeiState {
    /** Recipe object lookup. */
    @Shadow
    @Final
    private Table<String, Object, IRecipeWrapper> wrapperMaps;
    /** Recipe numeric lookup. */
    @Shadow
    @Final
    private Table<IRecipeCategory, Long, IRecipeWrapper> recipeWrappersByCategory;
    /** Category wrapper list. */
    @Shadow
    @Final
    private ListMultiMap<IRecipeCategory, IRecipeWrapper> recipeWrappersForCategories;
    /** Stable recipe numbers. */
    @Shadow
    @Final
    private Object2LongMap<IRecipeWrapper> recipeIds;
    /** Input ingredient index. */
    @Shadow
    @Final
    private RecipeMap recipeInputMap;
    /** Output ingredient index. */
    @Shadow
    @Final
    private RecipeMap recipeOutputMap;
    /** Hidden wrapper index. */
    @Shadow
    @Final
    private SetMultiMap<String, IRecipeWrapper> hiddenRecipes;
    /** Visible category cache. */
    @Shadow
    @Final
    private List<IRecipeCategory> recipeCategoriesVisibleCache;

    /** {@inheritDoc} */
    @Override
    public void removeMolecule(MoleculeCategory.Entry entry) {
        wrapperMaps.getRow(MoleculeCategory.UID).values().removeIf(value -> value == entry);
        for (IRecipeCategory category : new ArrayList<>(recipeWrappersByCategory.rowKeySet())) {
            if (!category.getUid().equals(MoleculeCategory.UID))
                continue;
            recipeWrappersByCategory.getRow(category).values().removeIf(value -> value == entry);
            recipeWrappersForCategories.remove(category, entry);
            detach(recipeInputMap, category, entry);
            detach(recipeOutputMap, category, entry);
        }
        recipeIds.removeLong(entry);
        hiddenRecipes.remove(MoleculeCategory.UID, entry);
        recipeCategoriesVisibleCache.clear();
    }

    /** Removes one owned wrapper and category memberships that no longer have recipes. */
    private static void detach(RecipeMap map, IRecipeCategory category, IRecipeWrapper entry) {
        var access = (HeiRecipeMapAccessor) (Object) map;
        var rows = access.avogadro$wrappers().getRow(category);
        var iterator = rows.entrySet().iterator();
        while (iterator.hasNext()) {
            var row = iterator.next();
            row.getValue().removeIf(value -> value == entry);
            if (row.getValue().isEmpty()) {
                access.avogadro$categories().remove(row.getKey(), category.getUid());
                iterator.remove();
            }
        }
    }
}
