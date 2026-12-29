/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.core.features.registries;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.features.ILocatable;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.features.IWirelessTermRegistry;
import appeng.api.implementations.tiles.IWirelessAccessPoint;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.util.DimensionalCoord;
import appeng.core.localization.PlayerMessages;
import appeng.core.sync.GuiBridge;
import appeng.items.tools.powered.ToolWirelessTerminal;
import appeng.tile.networking.TileWireless;
import appeng.util.Platform;

public final class WirelessRegistry implements IWirelessTermRegistry {

    private final List<IWirelessTermHandler> handlers;

    public WirelessRegistry() {
        this.handlers = new ArrayList<>();
    }

    @Override
    public void registerWirelessHandler(final IWirelessTermHandler handler) {
        if (handler != null) {
            this.handlers.add(handler);
        }
    }

    @Override
    public boolean isWirelessTerminal(final ItemStack is) {
        return getWirelessTerminalHandler(is) != null;
    }

    @Override
    public IWirelessTermHandler getWirelessTerminalHandler(final ItemStack is) {
        for (final IWirelessTermHandler h : this.handlers) {
            if (h.canHandle(is)) {
                return h;
            }
        }
        return null;
    }

    public static @Nullable IGrid getLinkedGrid(String key) {
        if (key == null || key.isEmpty()) return null;
        final long id;
        try {
            id = Long.parseLong(key);
        } catch (NumberFormatException e) {
            return null;
        }
        final ILocatable station = AEApi.instance().registries().locatable().getLocatableBy(id);
        if (!(station instanceof IGridHost host)) return null;
        final IGridNode node = host.getGridNode(ForgeDirection.UNKNOWN);
        return node == null ? null : node.getGrid();
    }

    private static boolean inRange(IWirelessAccessPoint wap, EntityPlayer player, boolean infiniteRange) {
        if (!wap.isActive()) return false;
        if (infiniteRange) return true;
        final DimensionalCoord pos = wap.getLocation();
        final double range = wap.getRange();
        return pos.getWorld() == player.worldObj && player.getDistanceSq(pos.x, pos.y, pos.z) < range * range;
    }

    public static @Nullable IWirelessAccessPoint findAccessPoint(IGrid grid, EntityPlayer player, boolean infiniteRange,
            @Nullable IWirelessAccessPoint cached) {
        if (cached != null && cached.getGrid() == grid && inRange(cached, player, infiniteRange)) return cached;
        for (final IGridNode node : grid.getMachines(TileWireless.class)) {
            final IWirelessAccessPoint wap = (IWirelessAccessPoint) node.getMachine();
            if (inRange(wap, player, infiniteRange)) return wap;
        }
        return null;
    }

    @Override
    public boolean checkRange(ItemStack item, EntityPlayer player) {
        if (Platform.isClient()) return false;
        final IWirelessTermHandler handler = this.getWirelessTerminalHandler(item);
        if (handler == null) return false;
        final IGrid grid = getLinkedGrid(handler.getEncryptionKey(item));
        return grid != null && findAccessPoint(grid, player, handler.hasInfinityRange(item), null) != null;
    }

    @Override
    public boolean performCheck(final ItemStack item, final EntityPlayer player) {
        return getCheckedGrid(item, player, this.getWirelessTerminalHandler(item)) != null;
    }

    public static @Nullable IGrid getCheckedGrid(ItemStack item, EntityPlayer player) {
        return getCheckedGrid(item, player, AEApi.instance().registries().wireless().getWirelessTerminalHandler(item));
    }

    public static @Nullable IGrid getCraftingGrid(ItemStack item, EntityPlayer player) {
        final IGrid grid = getCheckedGrid(item, player);
        if (grid == null) return null;
        final ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        if (security.hasPermission(player, SecurityPermissions.CRAFT)) return grid;
        player.addChatMessage(PlayerMessages.CraftingDenied.toChat());
        return null;
    }

    private static @Nullable IGrid getCheckedGrid(ItemStack item, EntityPlayer player, IWirelessTermHandler handler) {
        if (Platform.isClient()) return null;
        if (handler == null) {
            player.addChatMessage(PlayerMessages.DeviceNotWirelessTerminal.toChat());
            return null;
        }

        final String key = handler.getEncryptionKey(item);
        final IGrid grid = getLinkedGrid(key);
        if (grid == null) {
            player.addChatMessage(
                    (key == null || key.isEmpty() ? PlayerMessages.DeviceNotLinked
                            : PlayerMessages.StationCanNotBeLocated).toChat());
            return null;
        }
        if (findAccessPoint(grid, player, handler.hasInfinityRange(item), null) == null) {
            player.addChatMessage(PlayerMessages.OutOfRange.toChat());
            return null;
        }

        if (!handler.hasInfinityPower(item) && !handler.hasPower(player, 0.5, item)) {
            player.addChatMessage(PlayerMessages.DeviceNotPowered.toChat());
            return null;
        }

        return grid;
    }

    @Override
    public void openWirelessTerminalGui(final ItemStack item, final World w, final EntityPlayer player) {
        if (performCheck(item, player)) {
            if (item.getItem() instanceof ToolWirelessTerminal twt) {
                twt.openGui(item, w, player, null);
            } else {
                Platform.openGUI(player, null, null, GuiBridge.GUI_ME);
            }
        }
    }
}
