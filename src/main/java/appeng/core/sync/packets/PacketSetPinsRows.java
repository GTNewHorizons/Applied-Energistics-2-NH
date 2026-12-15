package appeng.core.sync.packets;

import net.minecraft.entity.player.EntityPlayer;

import org.jspecify.annotations.NullMarked;

import appeng.container.implementations.ContainerMEMonitorable;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

@NullMarked
public class PacketSetPinsRows extends AppEngPacket {

    private final int craftingRows;
    private final int playerRows;

    public PacketSetPinsRows(final ByteBuf stream) {
        this.craftingRows = stream.readByte();
        this.playerRows = stream.readByte();
    }

    public PacketSetPinsRows(int craftingRows, int playerRows) {
        this.craftingRows = craftingRows;
        this.playerRows = playerRows;

        final ByteBuf data = Unpooled.buffer();
        data.writeInt(this.getPacketID());
        data.writeByte(craftingRows);
        data.writeByte(playerRows);
        this.configureWrite(data);
    }

    @Override
    public void serverPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        if (player.openContainer instanceof ContainerMEMonitorable container) {
            container.setPinRows(this.craftingRows, this.playerRows);
        }
    }
}
