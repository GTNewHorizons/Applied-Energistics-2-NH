package com.glodblock.github.common.item;

import java.util.List;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.inventory.InventoryHandler;
import com.glodblock.github.inventory.gui.GuiType;
import com.glodblock.github.inventory.item.IItemInventory;
import com.glodblock.github.inventory.item.WirelessMagnet;
import com.glodblock.github.inventory.item.WirelessMagnetCardFilterInventory;
import com.glodblock.github.util.BlockPos;
import com.glodblock.github.util.NameConst;
import com.glodblock.github.util.Util;

import appeng.util.Platform;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class ItemMagnetCard extends ItemWirelessUpgradeCard implements IItemInventory {

    public ItemMagnetCard() {
        super(NameConst.ITEM_MAGNET_CARD);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (world.isRemote) return stack;
        if (player.isSneaking()) {
            WirelessMagnet.Mode mode = Platform.nextEnum(WirelessMagnet.getMode(stack));
            WirelessMagnet.setMode(stack, mode);
            player.addChatMessage(new ChatComponentTranslation(modeHint(mode)));
        } else {
            InventoryHandler.openGui(
                    player,
                    world,
                    new BlockPos(player.inventory.currentItem, 0, 0),
                    ForgeDirection.UNKNOWN,
                    GuiType.WIRELESS_MAGNET_FILTER);
        }
        return stack;
    }

    @Override
    public WirelessMagnetCardFilterInventory getInventory(ItemStack stack, World world, int x, int y, int z,
            EntityPlayer player) {
        if (stack.getItemDamage() != 0) WirelessMagnet.setMode(stack, WirelessMagnet.getMode(stack));
        Util.migrateWirelessInventory(Platform.openNbtData(stack), "MagnetFilter", WirelessMagnet.filterKey);
        return new WirelessMagnetCardFilterInventory(stack, x, null, player);
    }

    private static String modeHint(WirelessMagnet.Mode mode) {
        return NameConst.TT_KEY + NameConst.ITEM_MAGNET_CARD + "." + mode.name().toLowerCase(Locale.ROOT) + ".hint";
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(NameConst.i18n(modeHint(WirelessMagnet.getMode(stack))));
        lines.add(NameConst.i18n(NameConst.TT_MAGNET_CARD_CONFIG));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean hasEffect(ItemStack stack) {
        return WirelessMagnet.getMode(stack) != WirelessMagnet.Mode.Off;
    }
}
