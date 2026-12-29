package appeng.items.tools.powered;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;

import appeng.api.implementations.guiobjects.IGuiItem;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.core.sync.GuiBridge;
import appeng.items.contents.WirelessCraftingTerminalGuiObject;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.util.Platform;

public class ToolWirelessCraftingTerminal extends ToolWirelessTerminal implements IGuiItem {

    @Override
    public void openGui(ItemStack stack, World world, EntityPlayer player, Object mode) {
        Platform.openGUI(player, null, null, GuiBridge.GUI_CRAFTING_TERMINAL);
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

        AppEngInternalInventory.migrateLegacyInventory(tag, "CraftingMatrix", "crafting");
    }
}
