package com.glodblock.github.inventory.item;

import static appeng.util.Platform.nextEnum;
import static com.glodblock.github.client.UltraTerminalButtons.restockItems;
import static com.glodblock.github.inventory.item.WirelessMagnet.modeKey;

import java.util.Objects;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.util.Util;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.ITerminalPins;
import appeng.api.storage.MEMonitorHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.util.AECableType;
import appeng.items.contents.PinsHolder;
import appeng.items.contents.TerminalPins;
import appeng.items.tools.powered.ToolWirelessTerminal;
import appeng.me.storage.NullInventory;
import appeng.util.Platform;

public abstract class BaseWirelessInventory extends MEMonitorHandler implements IWirelessTerminal, ITerminalPins {

    protected final ItemStack target;
    protected final IAEItemPowerStorage ips;
    protected final int inventorySlot;

    protected final IGridNode grid;

    protected final PlayerSource source;
    protected final StorageChannel channel;
    protected WirelessMagnet.Mode magnetMode = WirelessMagnet.Mode.Off;
    protected EntityPlayer player;
    protected boolean restock;
    private final PinsHolder pins;

    @SuppressWarnings("unchecked")
    public BaseWirelessInventory(final ItemStack is, final int slot, IGridNode gridNode, EntityPlayer player,
            StorageChannel channel) {
        super(Objects.requireNonNull(Util.getWirelessInv(is, player, channel)));
        this.player = player;
        this.ips = (ToolWirelessTerminal) is.getItem();
        this.grid = gridNode;
        this.target = is;
        this.inventorySlot = slot;
        this.channel = channel;
        this.source = new PlayerSource(player, this);
        this.pins = PinsHolder.ofStack(is);
        this.readFromNBT();
    }

    @SuppressWarnings("unchecked")
    public BaseWirelessInventory(final ItemStack is, final int slot, IGridNode gridNode, EntityPlayer player,
            StorageChannel channel, boolean nullInventory) {
        super(new NullInventory<>());
        this.player = player;
        this.ips = (ToolWirelessTerminal) is.getItem();
        this.grid = gridNode;
        this.target = is;
        this.inventorySlot = slot;
        this.channel = channel;
        this.source = new PlayerSource(player, this);
        this.pins = PinsHolder.ofStack(is);
        this.readFromNBT();
    }

    private void readFromNBT() {
        NBTTagCompound data = Platform.openNbtData(this.target);
        this.setMagnetCardMode(WirelessMagnet.Mode.values()[data.getInteger(modeKey)]);
        this.setRestock(data.getBoolean(restockItems));
    }

    public StorageChannel getChannel() {
        return this.channel;
    }

    @Override
    public ItemStack getItemStack() {
        return this.target;
    }

    @Override
    public double extractAEPower(double amt, Actionable mode, PowerMultiplier usePowerMultiplier) {
        amt = usePowerMultiplier.multiply(amt);
        if (mode == Actionable.SIMULATE) {
            return usePowerMultiplier.divide(Math.min(amt, this.ips.getAECurrentPower(this.target)));
        }
        return usePowerMultiplier.divide(this.ips.extractAEPower(this.target, amt));
    }

    @Override
    public int getInventorySlot() {
        return this.inventorySlot;
    }

    @Override
    public IGridNode getGridNode(ForgeDirection dir) {
        return this.grid;
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection dir) {
        return AECableType.NONE;
    }

    @Override
    public void securityBreak() {
        this.getGridNode(ForgeDirection.UNKNOWN).getMachine().securityBreak();
    }

    @Override
    public void saveChanges() {}

    @Override
    public IGridNode getActionableNode() {
        return this.grid;
    }

    public PlayerSource getActionSource() {
        return this.source;
    }

    public void setMagnetCardMode(WirelessMagnet.Mode mode) {
        this.magnetMode = mode;
    }

    public WirelessMagnet.Mode getMagnetCardMode() {
        return this.magnetMode;
    }

    public void setMagnetCardNextMode() {
        setMagnetCardMode(nextEnum(getMagnetCardMode()));
    }

    public void setRestock(boolean val) {
        this.restock = val;
    }

    public boolean isRestock() {
        return this.restock;
    }

    protected long insertIntoNetwork(AEKey key, long amount) {
        try {
            return getActionableNode().getGrid().<IStorageGrid>getCache(IStorageGrid.class).getInventory()
                    .insert(key, amount, Actionable.MODULATE, getActionSource());
        } catch (Exception e) {
            return 0;
        }
    }

    public void saveSettings() {
        NBTTagCompound data = Platform.openNbtData(this.target);
        data.setBoolean(restockItems, this.restock);
        data.setInteger(modeKey, this.getMagnetCardMode().ordinal());
    }

    @Override
    public TerminalPins getPins(EntityPlayer player) {
        return this.pins.getPins(player);
    }

    @Override
    public IGrid getGrid() {
        return grid != null ? grid.getGrid() : null;
    }
}
