/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.integration.modules.NEIHelpers;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiCrafting;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;

import appeng.api.AEApi;
import appeng.api.exceptions.MissingIngredientError;
import appeng.api.exceptions.RegistrationError;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.recipes.IIngredient;
import appeng.api.storage.ICellWorkbenchItem;
import appeng.container.ContainerNull;
import appeng.core.AEConfig;
import appeng.recipes.game.CellUpgradeRecipe;
import appeng.recipes.game.ShapelessRecipe;
import appeng.util.Platform;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.NEIServerUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.DefaultOverlayRenderer;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.api.IRecipeOverlayRenderer;
import codechicken.nei.api.IStackPositioner;
import codechicken.nei.recipe.RecipeInfo;
import codechicken.nei.recipe.TemplateRecipeHandler;

public class NEIAEShapelessRecipeHandler extends TemplateRecipeHandler {

    @Override
    public void loadTransferRects() {
        this.transferRects.add(new TemplateRecipeHandler.RecipeTransferRect(new Rectangle(84, 23, 24, 18), "crafting"));
    }

    @Override
    public void loadCraftingRecipes(final String outputId, final Object... results) {
        if ((outputId.equals("crafting")) && (this.getClass() == NEIAEShapelessRecipeHandler.class)) {
            final List<IRecipe> recipes = CraftingManager.getInstance().getRecipeList();
            for (final IRecipe recipe : recipes) {
                if (recipe instanceof CellUpgradeRecipe upgrade) {
                    for (ItemStack cell : AEApi.instance().definitions().items().cell1k().maybeStack(1).asSet()) {
                        addCellUpgradeExample(upgrade, cell);
                    }
                }
                if ((recipe instanceof ShapelessRecipe)) {
                    if (((ShapelessRecipe) recipe).isEnabled()) {
                        final CachedShapelessRecipe cachedRecipe = new CachedShapelessRecipe((ShapelessRecipe) recipe);
                        cachedRecipe.computeVisuals();
                        this.arecipes.add(cachedRecipe);
                    }
                }
            }
        } else {
            super.loadCraftingRecipes(outputId, results);
        }
    }

    @Override
    public void loadCraftingRecipes(final ItemStack result) {
        final List<IRecipe> recipes = CraftingManager.getInstance().getRecipeList();
        for (final IRecipe recipe : recipes) {
            if (recipe instanceof CellUpgradeRecipe upgrade) {
                for (InventoryCrafting grid : upgrade.getUpgradeInputs(result)) {
                    ItemStack output = result.copy();
                    output.stackSize = 1;
                    this.arecipes.add(new CachedShapelessRecipe(grid, output));
                }
            }
            if ((recipe instanceof ShapelessRecipe)) {
                if (((ShapelessRecipe) recipe).isEnabled()
                        && NEIServerUtils.areStacksSameTypeCrafting(recipe.getRecipeOutput(), result)) {
                    final CachedShapelessRecipe cachedRecipe = new CachedShapelessRecipe((ShapelessRecipe) recipe);
                    cachedRecipe.computeVisuals();
                    this.arecipes.add(cachedRecipe);
                }
            }
        }
    }

    @Override
    public void loadUsageRecipes(final ItemStack ingredient) {
        final List<IRecipe> recipes = CraftingManager.getInstance().getRecipeList();
        for (final IRecipe recipe : recipes) {
            if (recipe instanceof CellUpgradeRecipe upgrade) {
                addCellUpgradeExample(upgrade, ingredient);
            }
            if ((recipe instanceof ShapelessRecipe)) {
                final CachedShapelessRecipe cachedRecipe = new CachedShapelessRecipe((ShapelessRecipe) recipe);

                if (((ShapelessRecipe) recipe).isEnabled()
                        && cachedRecipe.contains(cachedRecipe.ingredients, ingredient.getItem())) {
                    cachedRecipe.computeVisuals();
                    if (cachedRecipe.contains(cachedRecipe.ingredients, ingredient)) {
                        cachedRecipe.setIngredientPermutation(cachedRecipe.ingredients, ingredient);
                        this.arecipes.add(cachedRecipe);
                    }
                }
            }
        }
    }

    private void addCellUpgradeExample(CellUpgradeRecipe recipe, ItemStack ingredient) {
        if (ingredient.getItem() instanceof ICellWorkbenchItem) {
            var materials = AEApi.instance().definitions().materials();
            for (var definition : List.of(
                    materials.cardSticky(),
                    materials.cardInverter(),
                    materials.cardFuzzy(),
                    materials.cardOreFilter(),
                    materials.cardVoidOverflow(),
                    materials.cardDistribution(),
                    materials.cardSpeed())) {
                for (ItemStack card : definition.maybeStack(1).asSet()) {
                    if (addExample(recipe, ingredient, card)) return;
                }
            }
        } else if (ingredient.getItem() instanceof IUpgradeModule module) {
            var type = module.getType(ingredient);
            if (type == null) return;
            for (ItemStack cell : type.getSupported().keySet()) {
                if (cell.getItem() instanceof ICellWorkbenchItem && addExample(recipe, cell, ingredient)) return;
            }
        }
    }

    private boolean addExample(CellUpgradeRecipe recipe, ItemStack cell, ItemStack card) {
        InventoryCrafting grid = new InventoryCrafting(new ContainerNull(), 3, 3);
        grid.setInventorySlotContents(0, cell.copy().splitStack(1));
        grid.setInventorySlotContents(1, card.copy().splitStack(1));
        ItemStack result = recipe.getCraftingResult(grid);
        if (result == null) return false;
        this.arecipes.add(new CachedShapelessRecipe(grid, result));
        return true;
    }

    @Override
    public String getGuiTexture() {
        return "textures/gui/container/crafting_table.png";
    }

    @Override
    public String getOverlayIdentifier() {
        return "crafting";
    }

    @Override
    public Class<? extends GuiContainer> getGuiClass() {
        return GuiCrafting.class;
    }

    @Override
    public boolean hasOverlay(final GuiContainer gui, final Container container, final int recipe) {
        return (super.hasOverlay(gui, container, recipe))
                || ((this.isRecipe2x2(recipe)) && (RecipeInfo.hasDefaultOverlay(gui, "crafting2x2")));
    }

    @Override
    public IRecipeOverlayRenderer getOverlayRenderer(final GuiContainer gui, final int recipe) {
        final IRecipeOverlayRenderer renderer = super.getOverlayRenderer(gui, recipe);
        if (renderer != null) {
            return renderer;
        }

        final IStackPositioner positioner = RecipeInfo.getStackPositioner(gui, "crafting2x2");
        if (positioner == null) {
            return null;
        }

        return new DefaultOverlayRenderer(this.getIngredientStacks(recipe), positioner);
    }

    @Override
    public IOverlayHandler getOverlayHandler(final GuiContainer gui, final int recipe) {
        final IOverlayHandler handler = super.getOverlayHandler(gui, recipe);
        if (handler != null) {
            return handler;
        }

        return RecipeInfo.getOverlayHandler(gui, "crafting2x2");
    }

    private boolean isRecipe2x2(final int recipe) {
        for (final PositionedStack stack : this.getIngredientStacks(recipe)) {
            if ((stack.relx > 43) || (stack.rely > 24)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String getRecipeName() {
        return NEIClientUtils.translate("recipe.shapeless");
    }

    private class CachedShapelessRecipe extends TemplateRecipeHandler.CachedRecipe {

        private final List<PositionedStack> ingredients;
        private final PositionedStack result;

        CachedShapelessRecipe(InventoryCrafting grid, ItemStack output) {
            this.result = new PositionedStack(output, 119, 24);
            this.ingredients = new ArrayList<>();
            this.ingredients.add(new PositionedStack(grid.getStackInSlot(0), 25, 6));
            this.ingredients.add(new PositionedStack(grid.getStackInSlot(1), 43, 6));
        }

        public CachedShapelessRecipe(final ShapelessRecipe recipe) {
            this.result = new PositionedStack(recipe.getRecipeOutput(), 119, 24);
            this.ingredients = new ArrayList<>();
            this.setIngredients(recipe.getInput().toArray());
        }

        @Override
        public PositionedStack getResult() {
            return this.result;
        }

        @Override
        public List<PositionedStack> getIngredients() {
            return this.getCycledIngredients(NEIAEShapelessRecipeHandler.this.cycleticks / 20, this.ingredients);
        }

        private void setIngredients(final Object[] items) {
            final boolean useSingleItems = AEConfig.instance.disableColoredCableRecipesInNEI();
            for (int x = 0; x < 3; x++) {
                for (int y = 0; y < 3; y++) {
                    if (items.length > (y * 3 + x)) {
                        final IIngredient ing = (IIngredient) items[(y * 3 + x)];

                        try {
                            final ItemStack[] is = ing.getItemStackSet();
                            final PositionedStack stack = new PositionedStack(
                                    useSingleItems ? Platform.findPreferred(is) : ing.getItemStackSet(),
                                    25 + x * 18,
                                    6 + y * 18,
                                    false);
                            stack.setMaxSize(1);
                            this.ingredients.add(stack);
                        } catch (final RegistrationError | MissingIngredientError ignored) {

                        }
                    }
                }
            }
        }

        private void computeVisuals() {
            for (final PositionedStack p : this.ingredients) {
                p.generatePermutations();
            }

            this.result.generatePermutations();
        }
    }
}
