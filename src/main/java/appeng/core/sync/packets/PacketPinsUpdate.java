package appeng.core.sync.packets;

import java.io.IOException;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.config.PinsRows;
import appeng.api.stacks.AEKey;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.helpers.IPinsHandler;
import appeng.items.contents.PinList;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

@NullMarked
public class PacketPinsUpdate extends AppEngPacket {

    private final @Nullable AEKey[] list;
    private final int craftingRowsOrdinal;
    private final int playerRowsOrdinal;

    public PacketPinsUpdate(final ByteBuf stream) throws IOException {
        final int length = stream.readInt();
        if (length < 0 || length > PinList.TOTAL_SLOTS) {
            throw new IOException("Invalid pin count " + length);
        }
        this.craftingRowsOrdinal = stream.readInt();
        this.playerRowsOrdinal = stream.readInt();
        this.list = new AEKey[length];
        for (int i = 0; i < length; i++) {
            this.list[i] = AEKey.readKey(stream);
        }
    }

    public PacketPinsUpdate(@Nullable AEKey[] list, PinsRows craftingRows, PinsRows playerRows) throws IOException {
        this.list = list;
        this.craftingRowsOrdinal = craftingRows.ordinal();
        this.playerRowsOrdinal = playerRows.ordinal();

        final ByteBuf data = Unpooled.buffer();
        data.writeInt(this.getPacketID());
        data.writeInt(list.length);
        data.writeInt(this.craftingRowsOrdinal);
        data.writeInt(this.playerRowsOrdinal);
        for (AEKey key : list) {
            AEKey.writeKey(data, key);
        }
        this.configureWrite(data);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void clientPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        if (Minecraft.getMinecraft().currentScreen instanceof IPinsHandler iph) {
            iph.setPinsRows(
                    PacketSetPinsRows.rowsOf(this.craftingRowsOrdinal),
                    PacketSetPinsRows.rowsOf(this.playerRowsOrdinal));
            iph.setAEPins(this.list);
        }
    }
}
