package com.glodblock.github.loader.recipe;

import static com.glodblock.github.loader.ItemAndBlockHolder.ENERGY_CARD;
import static com.glodblock.github.util.Util.DimensionalCoordSide.hasEnergyCard;

import java.util.Arrays;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.glodblock.github.common.item.ItemBaseWirelessTerminal;

import appeng.util.Platform;

public class WirelessTerminalEnergyRecipe extends ShapelessRecipes {

    private final ItemStack installedTerm;
    public static ItemStack energyCard = ENERGY_CARD.stack();

    public WirelessTerminalEnergyRecipe(ItemStack term) {
        super(term, Arrays.asList(term, getEnergyCard()));
        this.installedTerm = installEnergyCard(term);
    }

    public static ItemStack getEnergyCard() {
        return energyCard;
    }

    @Override
    public boolean matches(InventoryCrafting inv, World w) {
        ItemStack term = inv.getStackInSlot(0);
        return term != null && term.getItem() == this.installedTerm.getItem()
                && super.matches(inv, w)
                && !hasEnergyCard(term);
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting inv) {
        return installEnergyCard(inv.getStackInSlot(0));
    }

    @Override
    public int getRecipeSize() {
        return 2;
    }

    private ItemStack installEnergyCard(ItemStack is) {
        is = is.copy();
        NBTTagCompound data = Platform.openNbtData(is);
        data.setBoolean(ItemBaseWirelessTerminal.infinityEnergyCard, true);
        is.setTagCompound(data);
        return is;
    }

    @Override
    public ItemStack getRecipeOutput() {
        return installedTerm;
    }
}
