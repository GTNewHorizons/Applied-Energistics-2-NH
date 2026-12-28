package thaumicenergistics.common.network;

import appeng.util.Platform;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import thaumicenergistics.common.network.packet.server.WrapperPacket_S;

/**
 * Handles all server-side ThE packets.
 *
 * @author Nividica
 *
 */
public class HandlerServer implements IMessageHandler<WrapperPacket_S, IMessage> {

    @Override
    public IMessage onMessage(final WrapperPacket_S message, final MessageContext ctx) {
        if (Platform.isSpectator(ctx.getServerHandler().playerEntity)) return null;

        message.execute();
        return null;
    }
}
