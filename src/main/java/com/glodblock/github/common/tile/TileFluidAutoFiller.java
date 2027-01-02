package com.glodblock.github.common.tile;

import static appeng.util.Platform.writeStackNBT;
import static com.glodblock.github.loader.RecipeLoader.BUCKET;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.MutablePair;
import org.jspecify.annotations.NonNull;

import com.glodblock.github.FluidCraft;
import com.glodblock.github.util.NameConst;
import com.glodblock.github.util.Util;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingProviderHelper;
import appeng.api.networking.events.MENetworkBootingStatusChange;
import appeng.api.networking.events.MENetworkChannelsChanged;
import appeng.api.networking.events.MENetworkCraftingPatternChange;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPowerStatusChange;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStackWatcher;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.util.AECableType;
import appeng.api.util.DimensionalCoord;
import appeng.helpers.Reflected;
import appeng.me.GridAccessException;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.grid.AENetworkInvTile;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.InvOperation;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.registry.GameRegistry;

public class TileFluidAutoFiller extends AENetworkInvTile
        implements ICraftingProvider, IStackWatcherHost, IGridTickable {

    private final AppEngInternalInventory inventory = new AppEngInternalInventory(this, 1);
    private final BaseActionSource source = new MachineSource(this);
    private final Set<AEFluidKey> fluids = new HashSet<>();
    private boolean fluidsLoaded;
    private boolean fluidsChangedWhileInactive;
    private final Item encodedPattern = GameRegistry.findItem(FluidCraft.MODID, NameConst.ITEM_FLUID_ENCODED_PATTERN);
    private IAEItemStack returnStack;
    private boolean isPowered;

    public IInventory getInventory() {
        return inventory;
    }

    @Reflected
    public TileFluidAutoFiller() {
        getProxy().setIdlePowerUsage(1D);
        getProxy().setFlags(GridFlags.REQUIRE_CHANNEL);
        inventory.setInventorySlotContents(0, BUCKET.copy());
    }

    @NonNull
    public ItemStack getContainerItem() {
        normalizeContainerItem();
        return getInventory().getStackInSlot(0);
    }

    public void setContainerItem(ItemStack is) {
        getInventory().setInventorySlotContents(0, is);
        normalizeContainerItem();
    }

    private void normalizeContainerItem() {
        ItemStack is = getInventory().getStackInSlot(0);
        if (is == null) {
            is = BUCKET.copy();
            getInventory().setInventorySlotContents(0, is);
        }
        is.stackSize = 1;
    }

    @Override
    public void onChangeInventory(IInventory inv, int slot, InvOperation mc, ItemStack removed, ItemStack added) {}

    @Override
    public int[] getAccessibleSlotsBySide(ForgeDirection whichSide) {
        return new int[0];
    }

    @Override
    public boolean canBeRotated() {
        return false;
    }

    public void updatePattern() {
        normalizeContainerItem();
        postEvent();
    }

    @TileEvent(TileEventType.WORLD_NBT_READ)
    public void readFromNBTEvent(NBTTagCompound data) {
        inventory.readFromNBT(data, "Inv");
        ItemStack container = inventory.getStackInSlot(0);
        this.setContainerItem(container);
    }

    @TileEvent(TileEventType.WORLD_NBT_WRITE)
    public NBTTagCompound writeToNBTEvent(NBTTagCompound data) {
        inventory.writeToNBT(data, "Inv");
        return data;
    }

    @NonNull
    @Override
    public IInventory getInternalInventory() {
        return inventory;
    }

    @Override
    public DimensionalCoord getLocation() {
        return new DimensionalCoord(this);
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection dir) {
        return AECableType.DENSE;
    }

    private IStorageGrid getStorageGrid() {
        try {
            return this.getProxy().getGrid().getCache(IStorageGrid.class);
        } catch (GridAccessException e) {
            return null;
        }
    }

    @Override
    public void provideCrafting(ICraftingProviderHelper craftingTracker) {
        IStorageGrid storage = getStorageGrid();
        if (storage == null) return;
        ItemStack containerItem = this.getContainerItem();

        if (!this.fluidsLoaded) {
            storage.getInventory().forEachAmount((key, amount) -> {
                if (key instanceof AEFluidKey fluidKey) {
                    this.fluids.add(fluidKey);
                }
            });
            this.fluidsLoaded = true;
        }
        for (AEFluidKey fluidKey : this.fluids) {
            Fluid fluid = fluidKey.getFluid();
            int maxCapacity = Util.FluidUtil.getCapacity(containerItem, fluid);
            if (maxCapacity == 0) continue;
            MutablePair<Integer, ItemStack> filled = Util.FluidUtil
                    .fillStack(containerItem.copy(), new FluidStack(fluid, maxCapacity));
            if (filled == null) continue;
            if (filled.right == null) continue;
            ItemStack pattern = getPattern(containerItem, filled.right, fluidKey.toAEStack(maxCapacity));
            ICraftingPatternItem patter = (ICraftingPatternItem) pattern.getItem();
            craftingTracker.addCraftingOption(this, patter.getPatternForItem(pattern, getWorldObj()));
        }
    }

    private ItemStack getPattern(ItemStack emptyContainer, ItemStack filledContainer, IAEFluidStack ifs) {
        NBTTagList in = new NBTTagList();
        NBTTagList out = new NBTTagList();
        in.appendTag(writeStackNBT(AEItemStack.create(emptyContainer), new NBTTagCompound()));
        in.appendTag(writeStackNBT(ifs, new NBTTagCompound()));
        out.appendTag(writeStackNBT(AEItemStack.create(filledContainer), new NBTTagCompound()));
        NBTTagCompound itemTag = new NBTTagCompound();
        itemTag.setTag("in", in);
        itemTag.setTag("out", out);
        itemTag.setBoolean("crafting", false);
        ItemStack pattern = new ItemStack(this.encodedPattern);
        pattern.setTagCompound(itemTag);
        return pattern;
    }

    protected NBTBase createItemTag(final ItemStack i) {
        final NBTTagCompound c = new NBTTagCompound();
        if (i != null) {
            Util.writeItemStackToNBT(i, c);
        }
        return c;
    }

    @Override
    public boolean pushPattern(ICraftingPatternDetails patternDetails, InventoryCrafting table) {
        this.returnStack = (IAEItemStack) patternDetails.getCondensedOutputs()[0];
        try {
            this.getProxy().getTick().alertDevice(this.getProxy().getNode());
        } catch (GridAccessException ignored) {

        }
        return true;
    }

    @Override
    public boolean isBusy() {
        return this.returnStack != null;
    }

    @Override
    public void updateWatcher(IStackWatcher newWatcher) {
        this.fluids.clear();
        this.fluidsLoaded = false;
        this.fluidsChangedWhileInactive = false;
        newWatcher.watchAll(true);
    }

    @Override
    public void onStackChange(AEKey what, long amount) {
        if (what instanceof AEFluidKey fluidKey && this.fluids.add(fluidKey)) {
            if (this.getProxy().isActive()) {
                this.postEvent();
            } else {
                this.fluidsChangedWhileInactive = true;
            }
        }
    }

    private boolean postEvent() {
        try {
            this.getProxy().getGrid()
                    .postEvent(new MENetworkCraftingPatternChange(this, getGridNode(ForgeDirection.UNKNOWN)));
            return true;
        } catch (GridAccessException ignored) {
            return false;
        }
    }

    @MENetworkEventSubscribe
    public void stateChange(final MENetworkPowerStatusChange p) {
        this.updatePowerState();
    }

    @MENetworkEventSubscribe
    public final void bootingRender(final MENetworkBootingStatusChange c) {
        this.updatePowerState();
    }

    @MENetworkEventSubscribe
    public void channelsChanged(final MENetworkChannelsChanged c) {
        this.updatePowerState();
    }

    private void updatePowerState() {
        boolean newState = false;
        try {
            newState = this.getProxy().isActive()
                    && this.getProxy().getEnergy().extractAEPower(1, Actionable.SIMULATE, PowerMultiplier.CONFIG)
                            > 0.0001;
        } catch (final GridAccessException ignored) {}
        if (this.fluidsChangedWhileInactive && this.getProxy().isActive()) {
            this.fluidsChangedWhileInactive = false;
            this.postEvent();
        }
        if (newState != this.isPowered) {
            this.isPowered = newState;
            this.markForUpdate();
        }
    }

    @Override
    public TickingRequest getTickingRequest(IGridNode node) {
        return new TickingRequest(1, 5, false, true);
    }

    boolean initialized = false;

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int TicksSinceLastCall) {
        if (!initialized) { // run postEvent on AE network is ready
            initialized = true;
            postEvent();
        }

        if (this.returnStack == null) return TickRateModulation.SLEEP;

        if (this.getStorageGrid() == null) {
            return TickRateModulation.SLOWER;
        }
        final MEStorage storage = getStorageGrid().getInventory();
        final AEKey key = this.returnStack.getKey();
        final long size = this.returnStack.getStackSize();
        if (storage.insert(key, size, Actionable.SIMULATE, this.source) >= size) {
            storage.insert(key, size, Actionable.MODULATE, this.source);
            this.returnStack = null;
            return TickRateModulation.SLEEP;
        } else {
            return TickRateModulation.SLOWER;
        }
    }

    @Override
    public boolean dropItems() {
        return false;
    }
}
