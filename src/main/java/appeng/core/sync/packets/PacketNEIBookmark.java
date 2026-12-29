package appeng.core.sync.packets;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.container.implementations.ContainerMEMonitorable;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class PacketNEIBookmark extends AppEngPacket {

    private ItemStack bookmarkItem;

    // automatic
    public PacketNEIBookmark(final ByteBuf stream) throws IOException {
        final ByteArrayInputStream bytes = new ByteArrayInputStream(stream.array());
        bytes.skip(stream.readerIndex());
        final NBTTagCompound comp = CompressedStreamTools.readCompressed(bytes);
        if (comp != null) {
            this.bookmarkItem = ItemStack.loadItemStackFromNBT(comp);
        }
    }

    // api
    public PacketNEIBookmark(final NBTTagCompound bookmarkItemComp) throws IOException {
        final ByteBuf data = Unpooled.buffer();

        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final DataOutputStream outputStream = new DataOutputStream(bytes);

        data.writeInt(this.getPacketID());

        CompressedStreamTools.writeCompressed(bookmarkItemComp, outputStream);
        data.writeBytes(bytes.toByteArray());

        this.configureWrite(data);
    }

    @Override
    public void serverPacketData(final INetworkInfo manager, final AppEngPacket packet, final EntityPlayer player) {
        final EntityPlayerMP pmp = (EntityPlayerMP) player;
        final Container con = pmp.openContainer;

        if (bookmarkItem != null && con instanceof ContainerMEMonitorable monitorable) {
            final MEStorage storage = monitorable.getStorage();
            final IEnergySource energy = monitorable.getPowerSource();
            if (energy == null) return;
            final BaseActionSource actionSource = monitorable.getActionSource();
            final InventoryAdaptor playerInventory = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);

            final AEItemKey request = AEItemKey.of(bookmarkItem);
            final ItemStack overflow = playerInventory.simulateAdd(bookmarkItem);
            final long amount = bookmarkItem.stackSize - (overflow == null ? 0 : overflow.stackSize);
            if (amount <= 0) return;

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
}
