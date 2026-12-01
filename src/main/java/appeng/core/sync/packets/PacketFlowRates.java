package appeng.core.sync.packets;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import appeng.api.stacks.AEKey;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.me.cache.ItemFlowGridCache.FlowRate;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class PacketFlowRates extends AppEngPacket {

    private final Map<AEKey, FlowRate> rates;

    public PacketFlowRates(final ByteBuf stream) throws IOException {
        final int size = stream.readInt();
        this.rates = new HashMap<>();
        for (int i = 0; i < size; i++) {
            final AEKey what = AEKey.readKey(stream);
            final long in = stream.readLong();
            final long out = stream.readLong();
            if (what != null) {
                this.rates.put(what, new FlowRate(in, out));
            }
        }
    }

    public PacketFlowRates(final Map<AEKey, FlowRate> rates) throws IOException {
        this.rates = rates;

        final ByteBuf buffer = Unpooled.buffer();
        buffer.writeInt(this.getPacketID());
        buffer.writeInt(rates.size());
        for (final Map.Entry<AEKey, FlowRate> entry : rates.entrySet()) {
            AEKey.writeKey(buffer, entry.getKey());
            buffer.writeLong(entry.getValue().in());
            buffer.writeLong(entry.getValue().out());
        }

        this.configureWrite(buffer);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void clientPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        if (Minecraft.getMinecraft().currentScreen instanceof GuiMEMonitorable monitorable) {
            monitorable.updateFlowRates(this.rates);
        }
    }
}
