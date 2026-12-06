package io.github.wurtzitane.avogadro.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import mezz.jei.api.recipe.IRecipeCategory;
import mezz.jei.api.recipe.IRecipeWrapper;
import mezz.jei.collect.ListMultiMap;
import mezz.jei.collect.Table;
import mezz.jei.recipes.RecipeMap;

/** Accesses pinned HEI indexes solely to detach replaced Avogadro recipes. */
@Mixin(value = RecipeMap.class, remap = false)
public interface HeiRecipeMapAccessor {
    /** Returns the ingredient-to-wrapper rows. @return mutable index */
    @Accessor("recipeWrapperTable")
    Table<IRecipeCategory, String, java.util.List<IRecipeWrapper>> avogadro$wrappers();

    /** Returns ingredient category membership. @return mutable category index */
    @Accessor("categoryUidMap")
    ListMultiMap<String, String> avogadro$categories();
}
