package com.glodblock.github.network;

import java.util.Objects;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

import com.glodblock.github.client.gui.container.ContainerLevelTerminal;
import com.glodblock.github.inventory.InventoryHandler;
import com.glodblock.github.inventory.gui.GuiType;
import com.glodblock.github.util.BlockPos;

import appeng.api.parts.ILevelEmitter;
import appeng.api.util.DimensionalCoord;
import appeng.container.PrimaryGui;
import appeng.container.interfaces.IContainerSubGui;
import appeng.core.sync.GuiBridge;
import appeng.util.Platform;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public class CPacketLevelTerminalCommands implements IMessage {

    private Action action;
    private long entryId;

    public enum Action {
        EDIT,
        BACK,
        ENABLE,
        DISABLE,
        ENABLE_ALL,
        DISABLE_ALL,
        RENAME
    }

    public CPacketLevelTerminalCommands() {}

    public CPacketLevelTerminalCommands(Action action, long entryId) {
        this.action = action;
        this.entryId = entryId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        action = Action.values()[buf.readInt()];
        switch (action) {
            case EDIT, RENAME -> entryId = buf.readLong();
            case BACK -> {}
            case ENABLE -> {}
            case DISABLE -> {}
            case ENABLE_ALL -> {}
            case DISABLE_ALL -> {}
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(action.ordinal());
        switch (action) {
            case EDIT, RENAME -> buf.writeLong(entryId);
            case BACK -> {}
            case ENABLE -> {}
            case DISABLE -> {}
            case ENABLE_ALL -> {}
            case DISABLE_ALL -> {}
        }
    }

    public static class Handler implements IMessageHandler<CPacketLevelTerminalCommands, IMessage> {

        @Override
        public IMessage onMessage(CPacketLevelTerminalCommands message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().playerEntity;

            if (Objects.requireNonNull(message.action) == Action.EDIT) {
                if (player.openContainer instanceof ContainerLevelTerminal terminal) {
                    final ContainerLevelTerminal.InvTracker entry = terminal.getEntry(message.entryId);
                    if (entry == null || !terminal.canModify(entry)) return null;
                    final TileEntity tile = getTile(entry);
                    if (tile == null || !Platform.hasPermissions(new DimensionalCoord(tile), player)) return null;
                    final PrimaryGui pGui = terminal.createPrimaryGui();

                    if (Platform.getPartFromTE(tile, entry.side) instanceof ILevelEmitter) {
                        InventoryHandler.openGui(
                                player,
                                tile.getWorldObj(),
                                new BlockPos(tile),
                                entry.side,
                                GuiType.LEVEL_EMITTER_PROXY);
                    } else {
                        InventoryHandler.openGui(
                                player,
                                tile.getWorldObj(),
                                new BlockPos(tile),
                                entry.side,
                                GuiType.LEVEL_MAINTAINER);
                    }

                    if (player.openContainer instanceof IContainerSubGui sg) {
                        sg.setPrimaryGui(pGui);
                    }
                }
            } else if (Objects.requireNonNull(message.action) == Action.RENAME) {
                if (player.openContainer instanceof ContainerLevelTerminal terminal) {
                    final ContainerLevelTerminal.InvTracker entry = terminal.getEntry(message.entryId);
                    if (entry == null || !terminal.canModify(entry)) return null;
                    final TileEntity tile = getTile(entry);
                    if (tile == null) return null;
                    final PrimaryGui pGui = terminal.createPrimaryGui();

                    Platform.openGUI(player, tile, entry.side, GuiBridge.GUI_RENAMER);

                    if (player.openContainer instanceof IContainerSubGui sg) {
                        sg.setPrimaryGui(pGui);
                    }
                }
            }
            return null;
        }

        /** Null when the machine was removed or unloaded since the list was last updated */
        private static TileEntity getTile(ContainerLevelTerminal.InvTracker entry) {
            final World world = DimensionManager.getWorld(entry.dim);
            if (world == null || !world.blockExists(entry.x, entry.y, entry.z)) return null;
            return world.getTileEntity(entry.x, entry.y, entry.z);
        }
    }
}
