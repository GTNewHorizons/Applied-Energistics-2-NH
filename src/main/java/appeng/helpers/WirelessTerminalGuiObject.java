/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.helpers;

import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.implementations.guiobjects.IPortableCell;
import appeng.api.implementations.tiles.IViewCellStorage;
import appeng.api.implementations.tiles.IWirelessAccessPoint;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalPins;
import appeng.api.storage.ITerminalTypeFilterProvider;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.AECableType;
import appeng.api.util.DimensionalCoord;
import appeng.api.util.IConfigManager;
import appeng.container.interfaces.IInventorySlotAware;
import appeng.core.features.registries.WirelessRegistry;
import appeng.core.localization.GuiText;
import appeng.items.contents.PinsHandler;
import appeng.items.contents.PinsHolder;
import appeng.items.contents.WirelessTerminalViewCells;
import appeng.util.TerminalSettings;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;

public class WirelessTerminalGuiObject implements IPortableCell, IActionHost, IInventorySlotAware, IViewCellStorage,
        ITerminalPins, IPrimaryGuiIconProvider, ICustomButtonProvider, ITerminalTypeFilterProvider {

    private final ItemStack effectiveItem;
    private final IWirelessTermHandler wth;
    protected final EntityPlayer myPlayer;
    private final IGrid targetGrid;
    private final IStorageGrid sg;
    private IWirelessAccessPoint myWap;
    private final int inventorySlot;
    private final WirelessTerminalViewCells viewCells;
    private final PinsHolder pinsInv;
    private final boolean infinityRange;
    private final boolean infinityEnergy;
    private final TerminalSettings terminalSettings = new TerminalSettings();

    public WirelessTerminalGuiObject(final IWirelessTermHandler wh, final ItemStack is, final EntityPlayer ep,
            final World w, final int x, final int y, final int z) {
        this.infinityRange = wh.hasInfinityRange(is);
        this.infinityEnergy = wh.hasInfinityPower(is);
        this.effectiveItem = is;
        this.myPlayer = ep;
        this.wth = wh;
        this.inventorySlot = x;
        this.viewCells = new WirelessTerminalViewCells(is);
        this.pinsInv = new PinsHolder(is);
        this.terminalSettings.readFromNBT(is.getTagCompound());

        this.targetGrid = WirelessRegistry.getLinkedGrid(wh.getEncryptionKey(is));
        this.sg = this.targetGrid == null ? null : this.targetGrid.getCache(IStorageGrid.class);

        if (getItemStack().getItem() instanceof ICustomButtonSource icbs) {
            customButtonDataObject = icbs.getCustomDataObject(this);
            customButtonDataObject.readData(getItemStack().getTagCompound());
        }
    }

    public double getRange() {
        if (this.infinityRange) return 16;
        if (this.myWap == null) return Double.MAX_VALUE;
        final DimensionalCoord pos = this.myWap.getLocation();
        return Math.sqrt(this.myPlayer.getDistanceSq(pos.x, pos.y, pos.z));
    }

    @Override
    public IMEMonitor<IAEItemStack> getItemInventory() {
        if (this.sg == null) {
            return null;
        }
        return this.sg.getItemInventory();
    }

    @Override
    public IMEMonitor<IAEFluidStack> getFluidInventory() {
        if (this.sg == null) {
            return null;
        }
        return this.sg.getFluidInventory();
    }

    @Override
    public @Nullable IMEMonitor<?> getMEMonitor(@NonNull IAEStackType<?> type) {
        if (this.sg == null) {
            return null;
        }
        return this.sg.getMEMonitor(type);
    }

    @Override
    public double extractAEPower(final double amt, final Actionable mode, final PowerMultiplier usePowerMultiplier) {
        if (this.wth != null && this.effectiveItem != null) {
            if (this.infinityEnergy) return amt;
            if (mode == Actionable.SIMULATE) {
                return this.wth.hasPower(this.myPlayer, amt, this.effectiveItem) ? amt : 0;
            }
            return this.wth.usePower(this.myPlayer, amt, this.effectiveItem) ? amt : 0;
        }
        return 0.0;
    }

    @Override
    public ItemStack getItemStack() {
        return this.effectiveItem;
    }

    @Override
    public IConfigManager getConfigManager() {
        return this.wth.getConfigManager(this.effectiveItem);
    }

    @Override
    public IGridNode getGridNode(final ForgeDirection dir) {
        return this.getActionableNode();
    }

    @Override
    public AECableType getCableConnectionType(final ForgeDirection dir) {
        return AECableType.NONE;
    }

    @Override
    public void securityBreak() {}

    @Override
    public IGridNode getActionableNode() {
        return this.rangeCheck() ? this.myWap.getActionableNode() : null;
    }

    public boolean rangeCheck() {
        // A grid split can leave the cached access point on a different network from the security station.
        if (this.targetGrid == null
                || WirelessRegistry.getLinkedGrid(this.wth.getEncryptionKey(this.effectiveItem)) != this.targetGrid) {
            this.myWap = null;
            return false;
        }
        this.myWap = WirelessRegistry.findAccessPoint(this.targetGrid, this.myPlayer, this.infinityRange, this.myWap);
        return this.myWap != null;
    }

    @Override
    public int getInventorySlot() {
        return this.inventorySlot;
    }

    @Override
    public IInventory getViewCellStorage() {
        return this.viewCells;
    }

    @Override
    public PinsHandler getPinsHandler(EntityPlayer player) {
        return pinsInv.getHandler(myPlayer);
    }

    @Override
    public IGrid getGrid() {
        return targetGrid;
    }

    @Override
    public GuiText getHostName() {
        return GuiText.WirelessTerminal;
    }

    public int getMode() {
        return this.getItemStack().getTagCompound().getInteger("mode");
    }

    public void writeInventory() {}

    public void readInventory() {}

    @Override
    public ItemStack getPrimaryGuiIcon() {
        return this.effectiveItem.copy();
    }

    private ICustomButtonDataObject customButtonDataObject;

    @Override
    public void writeCustomButtonData() {
        this.customButtonDataObject.writeData(this.getItemStack().getTagCompound());
    }

    @Override
    public void readCustomButtonData() {
        this.customButtonDataObject.readData(this.getItemStack().getTagCompound());
    }

    @Override
    public void initCustomButtons(int guiLeft, int guiTop, int xSize, int ySize, int xOffset, int yOffset,
            List<GuiButton> buttonList) {
        if (customButtonDataObject != null)
            customButtonDataObject.initCustomButtons(guiLeft, guiTop, xSize, ySize, xOffset, yOffset, buttonList);
    }

    @SideOnly(Side.CLIENT)
    @Override
    public boolean actionPerformedCustomButtons(final GuiButton btn) {
        return customButtonDataObject != null && customButtonDataObject.actionPerformedCustomButtons(btn);
    }

    @Override
    public ICustomButtonDataObject getDataObject() {
        return customButtonDataObject;
    }

    @Override
    public void setDataObject(ICustomButtonDataObject dataObject) {
        customButtonDataObject = dataObject;
    }

    @Override
    public @NonNull Reference2BooleanMap<IAEStackType<?>> getTypeFilter(EntityPlayer player) {
        return this.terminalSettings.getFilters(player).getFiltersMap();
    }

    @Override
    public void saveTypeFilter() {
        this.terminalSettings.writeToNBT(this.effectiveItem);
    }

    @Override
    public void saveSearchString(String searchString, EntityPlayer player) {
        this.effectiveItem.getTagCompound().setString("searchString", searchString);
    }

    @Override
    public @Nullable String getSearchString(EntityPlayer player) {
        return this.effectiveItem.getTagCompound().getString("searchString");
    }
}
