package appeng.core.sync.packets;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.container.implementations.ContainerInterfaceTerminal;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.helpers.IInterfaceHost;
import appeng.util.Platform;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class PacketToggleInterfaceVisibility extends AppEngPacket {

    private final int x, y, z, dim, side;

    public PacketToggleInterfaceVisibility(final ByteBuf stream) {
        this.x = stream.readInt();
        this.y = stream.readInt();
        this.z = stream.readInt();
        this.dim = stream.readInt();
        this.side = stream.readInt();
    }

    public PacketToggleInterfaceVisibility(int x, int y, int z, int dim, int side) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
        this.side = side;

        final ByteBuf data = Unpooled.buffer();
        data.writeInt(this.getPacketID());
        data.writeInt(x);
        data.writeInt(y);
        data.writeInt(z);
        data.writeInt(dim);
        data.writeInt(side);
        this.configureWrite(data);
    }

    @Override
    public void serverPacketData(final INetworkInfo manager, final AppEngPacket packet, final EntityPlayer player) {
        if (!(player.openContainer instanceof ContainerInterfaceTerminal container)) return;

        var world = DimensionManager.getWorld(this.dim);
        if (world == null || !world.blockExists(this.x, this.y, this.z)) return;

        final TileEntity te = world.getTileEntity(this.x, this.y, this.z);
        final IInterfaceHost host;
        if (Platform
                .getPartFromTE(te, ForgeDirection.getOrientation(this.side)) instanceof IInterfaceHost interfaceHost) {
            host = interfaceHost;
        } else if (te instanceof IInterfaceHost) {
            host = (IInterfaceHost) te;
        } else {
            return;
        }
        if (!container.canModify(host)) return;

        final var cm = host.getInterfaceDuality().getConfigManager();
        final YesNo current = (YesNo) cm.getSetting(Settings.INTERFACE_TERMINAL);
        cm.putSetting(Settings.INTERFACE_TERMINAL, current == YesNo.YES ? YesNo.NO : YesNo.YES);
        host.saveChanges();

        container.scheduleUpdate();
    }
}
