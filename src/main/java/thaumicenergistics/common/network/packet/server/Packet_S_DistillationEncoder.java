package thaumicenergistics.common.network.packet.server;

import net.minecraft.client.Minecraft;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import thaumicenergistics.common.container.ContainerDistillationPatternEncoder;
import thaumicenergistics.common.network.NetworkHandler;
import thaumicenergistics.common.tiles.TileDistillationPatternEncoder;

/**
 * {@link TileDistillationPatternEncoder} server-bound packet.
 *
 * @author Nividica
 *
 */
public class Packet_S_DistillationEncoder extends ThEServerPacket {

    private static final byte MODE_ENCODE = 1;
    private static final byte MODE_RESETASPECT = 2;
    private static final byte MODE_ENCODE_AND_MOVE = 3;
    private static final byte MODE_ENCODE_STACK_AND_MOVE = 4;

    @SideOnly(Side.CLIENT)
    public static void sendEncodePattern(boolean moveToInventory, boolean wholeStack) {
        // Create a new packet
        Packet_S_DistillationEncoder packet = new Packet_S_DistillationEncoder();

        // Set the player
        packet.player = Minecraft.getMinecraft().thePlayer;

        // Set the mode
        packet.mode = MODE_ENCODE;
        if (moveToInventory) {
            packet.mode = wholeStack ? MODE_ENCODE_STACK_AND_MOVE : MODE_ENCODE_AND_MOVE;
        }

        // Send it
        NetworkHandler.sendPacketToServer(packet);
    }

    @SideOnly(Side.CLIENT)
    public static void sendResetAspect() {
        // Create a new packet
        Packet_S_DistillationEncoder packet = new Packet_S_DistillationEncoder();

        // Set the player
        packet.player = Minecraft.getMinecraft().thePlayer;

        // Set the mode
        packet.mode = MODE_RESETASPECT;

        // Send it
        NetworkHandler.sendPacketToServer(packet);
    }

    @Override
    protected void readData(final ByteBuf stream) {}

    @Override
    protected void writeData(final ByteBuf stream) {}

    @Override
    public void execute() {
        if (!(this.player.openContainer instanceof ContainerDistillationPatternEncoder container)) {
            return;
        }

        switch (this.mode) {
            case MODE_ENCODE -> container.encodePattern(this.player);
            case MODE_ENCODE_AND_MOVE -> container.encodePatternAndMoveToInventory(this.player, false);
            case MODE_ENCODE_STACK_AND_MOVE -> container.encodePatternAndMoveToInventory(this.player, true);
            case MODE_RESETASPECT -> container.scanSourceItem();
        }
    }
}
