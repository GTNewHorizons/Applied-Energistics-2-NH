package appeng.core.sync.packets;

import java.io.IOException;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEKey;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.items.contents.TerminalPins;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

@NullMarked
public class PacketPinsUpdate extends AppEngPacket {

    private final List<AEKey> craftingPins;
    private final @Nullable AEKey[] playerPins;
    private final int craftingRows;
    private final int playerRows;

    public PacketPinsUpdate(final ByteBuf stream) throws IOException {
        this.craftingRows = TerminalPins.clampRows(stream.readByte());
        this.playerRows = TerminalPins.clampRows(stream.readByte());
        final int craftingCount = stream.readShort();
        if (craftingCount < 0 || craftingCount > TerminalPins.CRAFTING_SLOTS) {
            throw new IOException("Invalid crafting pin count " + craftingCount);
        }
        this.craftingPins = new ObjectArrayList<>(craftingCount);
        for (int i = 0; i < craftingCount; i++) {
            final AEKey key = AEKey.readKey(stream);
            if (key != null) {
                this.craftingPins.add(key);
            }
        }
        this.playerPins = new AEKey[TerminalPins.PLAYER_SLOTS];
        for (int i = 0; i < TerminalPins.PLAYER_SLOTS; i++) {
            this.playerPins[i] = AEKey.readKey(stream);
        }
    }

    public PacketPinsUpdate(TerminalPins pins) throws IOException {
        this.craftingPins = pins.getCraftingPins();
        this.playerPins = new AEKey[TerminalPins.PLAYER_SLOTS];
        for (int i = 0; i < TerminalPins.PLAYER_SLOTS; i++) {
            this.playerPins[i] = pins.getPlayerPin(i);
        }
        this.craftingRows = pins.getCraftingRows();
        this.playerRows = pins.getPlayerRows();

        final ByteBuf data = Unpooled.buffer();
        data.writeInt(this.getPacketID());
        data.writeByte(this.craftingRows);
        data.writeByte(this.playerRows);
        data.writeShort(this.craftingPins.size());
        for (AEKey key : this.craftingPins) {
            AEKey.writeKey(data, key);
        }
        for (AEKey key : this.playerPins) {
            AEKey.writeKey(data, key);
        }
        this.configureWrite(data);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void clientPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        if (Minecraft.getMinecraft().currentScreen instanceof GuiMEMonitorable gui) {
            gui.setPinRows(this.craftingRows, this.playerRows);
            gui.setPins(this.craftingPins, this.playerPins);
        }
    }
}
