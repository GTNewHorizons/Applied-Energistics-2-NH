package appeng.core.sync.packets;

import net.minecraft.entity.player.EntityPlayer;

import org.jspecify.annotations.NullMarked;

import appeng.api.config.PinsRows;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.helpers.IPinsHandler;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

@NullMarked
public class PacketSetPinsRows extends AppEngPacket {

    private final int craftingRowsOrdinal;
    private final int playerRowsOrdinal;

    public PacketSetPinsRows(final ByteBuf stream) {
        this.craftingRowsOrdinal = stream.readInt();
        this.playerRowsOrdinal = stream.readInt();
    }

    public PacketSetPinsRows(PinsRows craftingRows, PinsRows playerRows) {
        this.craftingRowsOrdinal = craftingRows.ordinal();
        this.playerRowsOrdinal = playerRows.ordinal();

        final ByteBuf data = Unpooled.buffer();
        data.writeInt(this.getPacketID());
        data.writeInt(this.craftingRowsOrdinal);
        data.writeInt(this.playerRowsOrdinal);
        this.configureWrite(data);
    }

    @Override
    public void serverPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        if (player.openContainer instanceof IPinsHandler container) {
            container.setPinsRows(rowsOf(this.craftingRowsOrdinal), rowsOf(this.playerRowsOrdinal));
        }
    }

    static PinsRows rowsOf(int ordinal) {
        return PinsRows.values()[Math.max(0, Math.min(ordinal, PinsRows.values().length - 1))];
    }
}
