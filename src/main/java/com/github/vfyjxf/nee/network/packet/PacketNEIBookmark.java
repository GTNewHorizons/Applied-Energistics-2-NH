package com.github.vfyjxf.nee.network.packet;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.github.vfyjxf.nee.utils.ItemUtils;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.container.implementations.ContainerMEMonitorable;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public class PacketNEIBookmark implements IMessage {

    private NBTTagCompound bookmarkItems;

    public PacketNEIBookmark() {}

    public PacketNEIBookmark(NBTTagCompound bookmarkItems) {
        this.bookmarkItems = bookmarkItems;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.bookmarkItems = ByteBufUtils.readTag(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeTag(buf, this.bookmarkItems);
    }

    public static final class Handler implements IMessageHandler<PacketNEIBookmark, IMessage> {

        @Override
        public IMessage onMessage(PacketNEIBookmark message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            final Container container = player.openContainer;

            if (message.bookmarkItems == null) {
                return null;
            }

            if (container instanceof ContainerMEMonitorable monitorable) {
                final MEStorage storage = monitorable.getStorage();
                final IEnergySource energy = monitorable.getPowerSource();
                if (energy == null) {
                    return null;
                }
                final BaseActionSource actionSource = monitorable.getActionSource();
                final InventoryAdaptor playerInventory = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);

                for (String key : message.bookmarkItems.func_150296_c()) {
                    final ItemStack bookmarkItem = ItemUtils
                            .loadItemStackFromNBT(message.bookmarkItems.getCompoundTag(key));
                    if (bookmarkItem == null || bookmarkItem.stackSize <= 0) {
                        continue;
                    }

                    final AEItemKey request = AEItemKey.of(bookmarkItem);
                    final ItemStack overflow = playerInventory.simulateAdd(bookmarkItem);
                    final long amount = bookmarkItem.stackSize - (overflow == null ? 0 : overflow.stackSize);
                    if (amount <= 0) {
                        continue;
                    }

                    final long extracted = StorageHelper
                            .poweredExtract(energy, storage, request, amount, actionSource, Actionable.MODULATE);
                    if (extracted > 0) {
                        final ItemStack leftover = playerInventory.addItems(request.toStack(extracted));
                        if (leftover != null) {
                            final ItemStack rejected = StorageHelper.notInserted(
                                    leftover,
                                    storage.insert(request, leftover.stackSize, Actionable.MODULATE, actionSource));
                            if (rejected != null) {
                                Platform.addToPlayerInvOrDrop(player, rejected);
                            }
                        }
                    }
                }
            }

            return null;
        }
    }
}
