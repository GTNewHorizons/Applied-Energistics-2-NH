/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.items.contents;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;

import org.jspecify.annotations.Nullable;

import appeng.api.implementations.guiobjects.INetworkTool;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.networking.IGridHost;
import appeng.tile.inventory.AppEngInternalInventory;

public class NetworkToolViewer implements INetworkTool {

    private static final String INV_TAG = "inv";

    private AppEngInternalInventory inv;
    private final ItemStack is;
    private final IGridHost gh;
    private final int size;
    @Nullable
    private NBTBase loadedTag;

    public NetworkToolViewer(final ItemStack is, final IGridHost gHost, final int size) {
        this.is = is;
        this.gh = gHost;
        this.size = size;
        this.load();
    }

    private void load() {
        this.inv = new AppEngInternalInventory(null, this.size * this.size);
        this.inv.readFromNBT(this.is.getTagCompound(), INV_TAG);
        this.loadedTag = this.getSavedTag();
    }

    @Nullable
    private NBTBase getSavedTag() {
        return this.is.hasTagCompound() ? this.is.getTagCompound().getTag(INV_TAG) : null;
    }

    /**
     * The contents of the tool, loaded again if something else changed them, like a memory card taking upgrades out.
     */
    private AppEngInternalInventory getInv() {
        if (this.getSavedTag() != this.loadedTag) this.load();
        return this.inv;
    }

    @Override
    public int getSize() {
        return this.size;
    }

    @Override
    public int getSizeInventory() {
        return this.inv.getSizeInventory();
    }

    @Override
    public ItemStack getStackInSlot(final int i) {
        return this.getInv().getStackInSlot(i);
    }

    @Override
    public ItemStack decrStackSize(final int i, final int j) {
        return this.getInv().decrStackSize(i, j);
    }

    @Override
    public ItemStack getStackInSlotOnClosing(final int i) {
        return this.getInv().getStackInSlotOnClosing(i);
    }

    @Override
    public void setInventorySlotContents(final int i, final ItemStack itemstack) {
        this.getInv().setInventorySlotContents(i, itemstack);
    }

    @Override
    public String getInventoryName() {
        return this.inv.getInventoryName();
    }

    @Override
    public boolean hasCustomInventoryName() {
        return this.inv.hasCustomInventoryName();
    }

    @Override
    public int getInventoryStackLimit() {
        return this.inv.getInventoryStackLimit();
    }

    @Override
    public void markDirty() {
        this.inv.markDirty();
        this.inv.writeToNBT(this.is, INV_TAG);
        this.loadedTag = this.getSavedTag();
    }

    @Override
    public boolean isUseableByPlayer(final EntityPlayer entityplayer) {
        return this.inv.isUseableByPlayer(entityplayer);
    }

    @Override
    public void openInventory() {
        this.inv.openInventory();
    }

    @Override
    public void closeInventory() {
        this.inv.closeInventory();
    }

    @Override
    public boolean isItemValidForSlot(final int i, final ItemStack itemstack) {
        return this.inv.isItemValidForSlot(i, itemstack) && itemstack.getItem() instanceof IUpgradeModule
                && ((IUpgradeModule) itemstack.getItem()).getType(itemstack) != null;
    }

    @Override
    public ItemStack getItemStack() {
        return this.is;
    }

    @Override
    public IGridHost getGridHost() {
        return this.gh;
    }
}
