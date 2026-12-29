package com.glodblock.github.common.item;

import com.glodblock.github.FluidCraft;
import com.glodblock.github.common.tabs.FluidCraftingTabs;

import cpw.mods.fml.common.registry.GameRegistry;

public class ItemWirelessUpgradeCard extends FCBaseItem {

    private final String name;

    public ItemWirelessUpgradeCard(String name) {
        this.name = name;
        setMaxStackSize(1);
        setUnlocalizedName(name);
        setTextureName(FluidCraft.resource(name).toString());
    }

    @Override
    public ItemWirelessUpgradeCard register() {
        GameRegistry.registerItem(this, this.name, FluidCraft.MODID);
        setCreativeTab(FluidCraftingTabs.INSTANCE);
        return this;
    }
}
