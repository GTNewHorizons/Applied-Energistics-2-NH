package com.glodblock.github.common.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;

import com.glodblock.github.FluidCraft;
import com.glodblock.github.common.tabs.FluidCraftingTabs;
import com.glodblock.github.loader.IRegister;
import com.glodblock.github.util.NameConst;
import com.glodblock.github.util.Util;

import appeng.api.AEApi;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.core.sync.GuiBridge;
import appeng.items.contents.WirelessCraftingTerminalGuiObject;
import cpw.mods.fml.common.registry.GameRegistry;

public class ItemWirelessCraftingTerminal extends ItemBaseWirelessTerminal
        implements IRegister<ItemWirelessCraftingTerminal> {

    public ItemWirelessCraftingTerminal() {
        super(GuiBridge.GUI_CRAFTING_TERMINAL);
        setUnlocalizedName(NameConst.ITEM_WIRELESS_CRAFTING_TERMINAL);
        setTextureName(FluidCraft.resource(NameConst.ITEM_WIRELESS_CRAFTING_TERMINAL).toString());
    }

    @Override
    public ItemWirelessCraftingTerminal register() {
        GameRegistry.registerItem(this, NameConst.ITEM_WIRELESS_CRAFTING_TERMINAL, FluidCraft.MODID);
        AEApi.instance().registries().wireless().registerWirelessHandler(this);
        setCreativeTab(FluidCraftingTabs.INSTANCE);
        return this;
    }

    @Override
    public String getEncryptionKey(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag != null && !tag.hasKey("encryptionKey") && tag.hasKey("key", NBT.TAG_STRING))
            return tag.getString("key");
        return super.getEncryptionKey(stack);
    }

    @Override
    public void setEncryptionKey(ItemStack stack, String key, String name) {
        migrateLegacyData(stack);
        super.setEncryptionKey(stack, key, name);
    }

    @Override
    public IGuiItemObject getGuiObject(ItemStack stack, World world, EntityPlayer player, int x, int y, int z) {
        migrateLegacyData(stack);
        return new WirelessCraftingTerminalGuiObject(this, stack, player, world, x, y, z);
    }

    private void migrateLegacyData(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) return;
        if (tag.hasKey("key", NBT.TAG_STRING)) {
            tag.setString("encryptionKey", getEncryptionKey(stack));
            tag.removeTag("key");
        }

        double capacity = getAEMaxPower(stack);
        if (getAECurrentPower(stack) > capacity) tag.setDouble("internalCurrentPower", capacity);
        if (tag.getDouble("internalMaxPower") > capacity) tag.setDouble("internalMaxPower", capacity);

        Util.migrateWirelessInventory(tag, "CraftingMatrix", "crafting");
    }
}
