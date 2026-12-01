/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.container.implementations;

import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.behaviors.ContainerTransfer;
import appeng.api.behaviors.ItemSlotAccess;
import appeng.api.config.Actionable;
import appeng.api.config.PinsRows;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.SecurityPermissions;
import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.implementations.guiobjects.IPortableCell;
import appeng.api.implementations.tiles.IMEChest;
import appeng.api.implementations.tiles.IViewCellStorage;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalHost;
import appeng.api.storage.ITerminalPins;
import appeng.api.storage.ITerminalTypeFilterProvider;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IConfigManager;
import appeng.api.util.IConfigurableObject;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.container.AEBaseContainer;
import appeng.container.guisync.GuiSync;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotRestrictedInput;
import appeng.container.slot.SlotRestrictedInput.PlacableItemType;
import appeng.container.sync.ActionHandler;
import appeng.container.sync.StreamCodecs;
import appeng.container.sync.SyncCodecs;
import appeng.container.sync.SyncRegistrar;
import appeng.container.sync.handlers.ObjectSyncHandler;
import appeng.core.AEConfig;
import appeng.core.AELog;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketFlowRates;
import appeng.core.sync.packets.PacketMonitorableTypeFilter;
import appeng.core.sync.packets.PacketValueConfig;
import appeng.helpers.IPinsHandler;
import appeng.helpers.MonitorableAction;
import appeng.helpers.WirelessTerminalGuiObject;
import appeng.items.contents.PinsHandler;
import appeng.items.misc.ItemMEStackPacket;
import appeng.items.storage.ItemViewCell;
import appeng.me.cache.ItemFlowGridCache;
import appeng.me.cache.ItemFlowGridCache.FlowRate;
import appeng.me.cache.NetworkMonitor;
import appeng.me.helpers.ChannelPowerSrc;
import appeng.util.ConfigManager;
import appeng.util.IConfigManagerHost;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import appeng.util.inv.AdaptorPlayerHand;
import cpw.mods.fml.common.network.ByteBufUtils;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap.Entry;

public class ContainerMEMonitorable extends AEBaseContainer
        implements IConfigManagerHost, IConfigurableObject, IPinsHandler {

    private final SlotRestrictedInput[] cellView = new SlotRestrictedInput[5];

    private final Map<IAEStackType<?>, IMEMonitor<?>> monitors = new IdentityHashMap<>();
    private @Nullable ICraftingGrid craftingGrid;
    private @Nullable TerminalSession terminalSession;

    private final IConfigManager clientCM;
    private final ITerminalHost host;
    private Reference2BooleanMap<IAEStackType<?>> typeFilters;

    private PinsHandler pinsHandler = null;

    @GuiSync(99)
    public boolean canAccessViewCells = false;

    @GuiSync(98)
    public boolean hasPower = false;

    @GuiSync(100)
    public boolean flowTrackingActive = false;

    private IConfigManagerHost gui;
    private IConfigManager serverCM;
    private IGridNode networkNode;

    private int flowRateSyncCounter = 0;
    private boolean lastFlowRatesEmpty = true;

    public final ActionHandler<Integer> toggleViewCellAction;

    private final ObjectSyncHandler<String> savedSearchSync;

    public ContainerMEMonitorable(final InventoryPlayer ip, final ITerminalHost monitorable) {
        this(ip, monitorable, true);
    }

    protected ContainerMEMonitorable(final InventoryPlayer ip, final ITerminalHost monitorable,
            final boolean bindInventory) {
        super(ip, monitorable);

        this.host = monitorable;
        this.clientCM = new ConfigManager(this);

        this.clientCM.registerSetting(Settings.SORT_BY, SortOrder.NAME);
        this.clientCM.registerSetting(Settings.VIEW_MODE, ViewItems.ALL);
        this.clientCM.registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING);

        if (Platform.isServer()) {
            if (monitorable instanceof ITerminalPins t) {
                this.pinsHandler = t.getPinsHandler(ip.player);
            }

            this.serverCM = monitorable.getConfigManager();

            IStorageGrid storageGrid = null;
            for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
                IMEMonitor<?> monitor = monitorable.getMEMonitor(type);
                if (monitor != null) {
                    this.monitors.put(type, monitor);
                    if (storageGrid == null && monitor instanceof NetworkMonitor<?>networkMonitor) {
                        storageGrid = networkMonitor.getGrid().getCache(IStorageGrid.class);
                        this.craftingGrid = networkMonitor.getGrid().getCache(ICraftingGrid.class);
                    }
                }
            }
            this.terminalSession = new TerminalSession(monitorable.getInventory(), storageGrid);

            if (monitorable instanceof IGridHost igh) {
                this.networkNode = igh.getGridNode(ForgeDirection.UNKNOWN);
            }

            if (monitorable instanceof IPortableCell pc) {
                this.setPowerSource(pc);
            } else if (monitorable instanceof IMEChest imc) {
                this.setPowerSource(imc);
            } else if (this.networkNode != null) {
                final IGrid g = this.networkNode.getGrid();
                if (g != null) {
                    this.setPowerSource(new ChannelPowerSrc(this.networkNode, g.getCache(IEnergyGrid.class)));
                }
            }

            if (monitorable instanceof ITerminalTypeFilterProvider provider) {
                this.typeFilters = provider.getTypeFilter(ip.player);
            }
        }

        this.canAccessViewCells = false;
        if (monitorable instanceof IViewCellStorage vcs) {
            for (int y = 0; y < 5; y++) {
                this.cellView[y] = new SlotRestrictedInput(
                        PlacableItemType.VIEW_CELL,
                        vcs.getViewCellStorage(),
                        y,
                        206,
                        y * 18 + 8,
                        this.getInventoryPlayer());
                this.cellView[y].setAllowEdit(this.canAccessViewCells);
                this.addSlotToContainer(this.cellView[y]);
            }
        }

        if (bindInventory) {
            this.bindPlayerInventory(ip, 0, 0);
        }

        final SyncRegistrar sync = this.syncRegistrar();
        this.toggleViewCellAction = sync.actionC2S("toggleViewCell", StreamCodecs.intValue())
                .onServerAction(this::toggleViewCell);
        this.savedSearchSync = sync
                .object(
                        "savedSearch",
                        SyncCodecs.of(
                                "String",
                                ByteBufUtils::writeUTF8String,
                                ByteBufUtils::readUTF8String,
                                String::new,
                                String::equals),

                        this.host.getSearchString(ip.player))
                .onServerChange(
                        (oldValue, newValue) -> this.host.saveSearchString(newValue, this.getPlayerInv().player))
                .onClientChange(
                        (oldValue, newValue) -> {
                            if (this.gui instanceof GuiMEMonitorable gm) gm.memoryTextUpdated();
                        });
    }

    public IGridNode getNetworkNode() {
        return this.networkNode;
    }

    @Override
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void detectAndSendChanges() {
        if (Platform.isServer()) {
            for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
                if (this.monitors.get(type) != this.host.getMEMonitor(type)) {
                    this.setValidContainer(false);
                    return;
                }
            }

            this.updateFlowTrackingState();

            for (final Settings set : this.clientCM.getSettings()) {
                final Enum<?> sideLocal = this.serverCM.getSetting(set);
                final Enum<?> sideRemote = this.clientCM.getSetting(set);

                if (sideLocal != sideRemote) {
                    this.clientCM.putSetting(set, sideLocal);
                    try {
                        this.sendToCrafters(new PacketValueConfig(set.name(), sideLocal.name()));
                    } catch (final IOException e) {
                        AELog.debug(e);
                    }
                }
            }

            if (pinsHandler != null) {
                updatePins(false);
            }

            if (!this.crafters.isEmpty()) {
                this.terminalSession.emitUpdate(this.windowId, this.getCraftables(), this::sendToCrafters);
            }

            this.updatePowerStatus();
            this.updateFlowRates();

            final boolean oldAccessible = this.canAccessViewCells;
            this.canAccessViewCells = this.host instanceof WirelessTerminalGuiObject
                    || this.hasAccess(SecurityPermissions.BUILD, false);
            if (this.canAccessViewCells != oldAccessible) {
                for (int y = 0; y < 5; y++) {
                    if (this.cellView[y] != null) {
                        this.cellView[y].setAllowEdit(this.canAccessViewCells);
                    }
                }
            }

            super.detectAndSendChanges();
        }
    }

    protected void updatePowerStatus() {
        try {
            if (this.networkNode != null) {
                this.setPowered(this.networkNode.isActive());
            } else if (this.getPowerSource() instanceof IEnergyGrid) {
                this.setPowered(((IEnergyGrid) this.getPowerSource()).isNetworkPowered());
            } else {
                this.setPowered(
                        this.getPowerSource().extractAEPower(1, Actionable.SIMULATE, PowerMultiplier.CONFIG) > 0.8);
            }
        } catch (final Throwable t) {
            // :P
        }
    }

    private void updateFlowTrackingState() {
        boolean active = false;

        if (AEConfig.instance.enableItemFlowTracking && this.networkNode != null) {
            final IGrid grid = this.networkNode.getGrid();
            if (grid != null) {
                final ItemFlowGridCache flowCache = grid.getCache(ItemFlowGridCache.class);
                active = flowCache.isTrackingEnabled();
            }
        }

        this.flowTrackingActive = active;

        if (!active && this.serverCM.getSetting(Settings.VIEW_MODE) == ViewItems.FLOWING) {
            this.serverCM.putSetting(Settings.VIEW_MODE, ViewItems.ALL);
        }
    }

    private void updateFlowRates() {
        if (!AEConfig.instance.enableItemFlowTracking || this.networkNode == null) {
            return;
        }

        if (++this.flowRateSyncCounter < 10) {
            return;
        }

        this.flowRateSyncCounter = 0;

        final IGrid grid = this.networkNode.getGrid();
        if (grid == null) {
            return;
        }

        final ItemFlowGridCache flowCache = grid.getCache(ItemFlowGridCache.class);
        final Map<IAEStack<?>, FlowRate> rates = flowCache.getAllRecentFlow();
        if (rates.isEmpty() && this.lastFlowRatesEmpty) {
            return;
        }
        this.lastFlowRatesEmpty = rates.isEmpty();

        try {
            final PacketFlowRates packet = new PacketFlowRates(rates);
            for (final Object c : this.crafters) {
                if (c instanceof EntityPlayerMP player) {
                    NetworkHandler.instance.sendTo(packet, player);
                }
            }
        } catch (final IOException e) {
            AELog.debug(e);
        }
    }

    @Override
    public void onUpdate(final String field, final Object oldValue, final Object newValue) {
        if (field.equals("canAccessViewCells")) {
            for (int y = 0; y < 5; y++) {
                if (this.cellView[y] != null) {
                    this.cellView[y].setAllowEdit(this.canAccessViewCells);
                }
            }
        }

        super.onUpdate(field, oldValue, newValue);
    }

    @Override
    public void addCraftingToCrafters(final ICrafting c) {
        super.addCraftingToCrafters(c);
        if (Platform.isServer() && c instanceof EntityPlayerMP player) {
            if (this.host instanceof ITerminalTypeFilterProvider provider) {
                this.typeFilters = provider.getTypeFilter(player);
                try {
                    NetworkHandler.instance.sendTo(new PacketMonitorableTypeFilter(this.typeFilters), player);
                } catch (final IOException e) {
                    AELog.debug(e);
                }
            }
        }
    }

    private Set<AEKey> getCraftables() {
        return this.craftingGrid == null ? Collections.emptySet() : this.craftingGrid.getCraftables();
    }

    protected boolean isCraftable(AEKey key) {
        return this.getCraftables().contains(key);
    }

    private void sendToCrafters(final AppEngPacket packet) {
        for (final Object c : this.crafters) {
            if (c instanceof EntityPlayerMP player) {
                NetworkHandler.instance.sendTo(packet, player);
            }
        }
    }

    @Override
    public void onContainerClosed(final EntityPlayer player) {
        super.onContainerClosed(player);

        if (this.terminalSession != null) {
            this.terminalSession.close();
        }
    }

    @Override
    @SuppressWarnings({ "rawtypes" })
    public void updateSetting(final IConfigManager manager, final Enum settingName, final Enum newValue) {
        if (this.getGui() != null) {
            this.getGui().updateSetting(manager, settingName, newValue);
        }
    }

    @Override
    public IConfigManager getConfigManager() {
        if (Platform.isServer()) {
            return this.serverCM;
        }
        return this.clientCM;
    }

    public ItemStack[] getViewCells() {
        final ItemStack[] list = new ItemStack[this.cellView.length];

        for (int x = 0; x < this.cellView.length; x++) {
            list[x] = this.cellView[x].getStack();
        }

        return list;
    }

    public SlotRestrictedInput getCellViewSlot(final int index) {
        return this.cellView[index];
    }

    public SlotRestrictedInput[] getCellViewSlots() {
        return this.cellView;
    }

    public void toggleViewCell(int slotIdx) {
        if (!this.canAccessViewCells) return;
        Slot slot = getSlot(slotIdx);
        if (!(slot instanceof SlotRestrictedInput)) return;
        ItemStack cellStack = slot.getStack();
        if (cellStack == null) return;
        if (!(cellStack.getItem() instanceof ItemViewCell viewCell)) return;
        viewCell.toggleViewMode(cellStack);
        detectAndSendChanges();
    }

    public void updateTypeFilters(Reference2BooleanMap<IAEStackType<?>> map) {
        if (this.host instanceof ITerminalTypeFilterProvider provider) {
            for (Entry<IAEStackType<?>> entry : map.reference2BooleanEntrySet()) {
                this.typeFilters.put(entry.getKey(), entry.getBooleanValue());
            }

            provider.saveTypeFilter();
        }
    }

    public boolean isPowered() {
        return this.hasPower;
    }

    private void setPowered(final boolean isPowered) {
        this.hasPower = isPowered;
    }

    private IConfigManagerHost getGui() {
        return this.gui;
    }

    public void setGui(@NonNull final IConfigManagerHost gui) {
        this.gui = gui;
    }

    public boolean isAPatternTerminal() {
        return false;
    }

    public MEStorage getStorage() {
        return this.host.getInventory();
    }

    public void updatePins(boolean forceUpdate) {
        if (pinsHandler == null) return;
        pinsHandler.update(forceUpdate);
    }

    @Override
    public void setPin(IAEStack<?> is, int idx) {
        if (pinsHandler == null || !(host instanceof ITerminalPins itp)) return;

        pinsHandler.setPin(idx, is);
        updatePins(true);
    }

    @Override
    public IAEStack<?> getPin(int idx) {
        if (pinsHandler == null) return null;
        return pinsHandler.getPin(idx);
    }

    @Override
    public void setPinsRows(PinsRows craftingRows, PinsRows playerRows) {
        if (pinsHandler == null) return;
        pinsHandler.setPinsRows(craftingRows, playerRows);
        updatePins(true);
    }

    public PinsRows getCraftingPinsRows() {
        return pinsHandler != null ? pinsHandler.getCraftingPinsRows() : PinsRows.DISABLED;
    }

    public PinsRows getPlayerPinsRows() {
        return pinsHandler != null ? pinsHandler.getPlayerPinsRows() : PinsRows.DISABLED;
    }

    public PinsHandler getPinsHandler() {
        return pinsHandler;
    }

    private boolean isVisible(AEKeyType keyType) {
        if (this.typeFilters == null) return true;
        for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
            if (type.getKeyType() == keyType) {
                return this.typeFilters.getBoolean(type);
            }
        }
        return false;
    }

    public void doMonitorableAction(MonitorableAction action, int custom, final EntityPlayerMP player) {
        final MEStorage storage = this.getStorage();
        final boolean itemsVisible = this.isVisible(AEKeyType.items());
        AEItemKey slotKey = null;
        if (itemsVisible && this.getTargetStack() instanceof IAEItemStack ais && storage.getAmount(ais.getKey()) > 0) {
            slotKey = (AEItemKey) ais.getKey();
        }

        final ItemStack tempHand = player.inventory.getItemStack();
        if (tempHand != null && tempHand.getItem() instanceof ItemMEStackPacket) {
            if (this.getPowerSource() == null) return;
            final IAEStack<?> tempAes = ItemMEStackPacket.toAEStack(tempHand);
            if (tempAes == null || !this.isVisible(tempAes.getKey().getType())) return;

            final long inserted = this.poweredInsert(storage, tempAes.getKey(), tempAes.getStackSize());
            if (inserted <= 0) return;

            player.inventory.setItemStack(null);
            this.updateHeld(player);

            final long leftover = tempAes.getStackSize() - inserted;
            if (leftover > 0) Platform.handleLeftover(player, tempAes.getKey(), leftover);

            return;
        }

        switch (action) {
            case AUTO_CRAFT -> {} // handled in PacketMonitorableAction
            case SET_PIN -> {
                IAEStack<?> targetStack = getTargetStack();
                if (targetStack == null) return;
                this.setPin(targetStack, custom);
            }
            case UNSET_PIN -> {
                this.setPin(null, custom);
            }
            case SHIFT_CLICK -> { // shift left click
                if (this.getPowerSource() == null || slotKey == null) {
                    return;
                }

                final int maxSize = slotKey.getReadonlyStack().getMaxStackSize();
                final InventoryAdaptor adaptor = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);
                final ItemStack overflow = adaptor.simulateAdd(slotKey.toStack(maxSize));
                final long toMove = maxSize - (overflow == null ? 0 : overflow.stackSize);

                final long extracted = this.poweredExtract(storage, slotKey, toMove);
                if (extracted > 0) {
                    adaptor.addItems(slotKey.toStack(extracted));
                }
            }
            case PICKUP_SINGLE, ROLL_UP -> { // shift right click, roll up
                if (this.getPowerSource() == null || slotKey == null) {
                    return;
                }

                final ItemStack hand = player.inventory.getItemStack();

                if (hand != null) {
                    if (hand.stackSize >= hand.getMaxStackSize()) return;
                    if (!Platform.isSameItemPrecise(slotKey.getReadonlyStack(), hand)) return;
                }

                final long extracted = this.poweredExtract(storage, slotKey, 1);
                if (extracted > 0) {
                    final InventoryAdaptor ia = new AdaptorPlayerHand(player);

                    final ItemStack fail = ia.addItems(slotKey.toStack(extracted));
                    if (fail != null) {
                        storage.insert(slotKey, fail.stackSize, Actionable.MODULATE, this.getActionSource());
                    }

                    this.updateHeld(player);
                }
            }
            case PICKUP_OR_SET_DOWN -> { // left click
                if (this.getPowerSource() == null || !itemsVisible) {
                    return;
                }

                final ItemStack hand = player.inventory.getItemStack();
                if (hand == null) {
                    if (slotKey == null) return;

                    this.pickupStoredItems(slotKey, player, storage);
                } else {
                    final long inserted = this.poweredInsert(storage, AEItemKey.of(hand), hand.stackSize);
                    player.inventory.setItemStack(StorageHelper.notInserted(hand, inserted));
                    this.updateHeld(player);
                }
            }
            case SPLIT_OR_PLACE_SINGLE -> { // right click
                if (this.getPowerSource() == null || !itemsVisible) {
                    return;
                }

                final ItemStack hand = player.inventory.getItemStack();
                if (hand == null) {
                    if (slotKey == null) return;

                    this.splitStoredItems(slotKey, player, storage);
                } else {
                    this.placeSingle(storage, hand, player);
                }
            }
            case ROLL_DOWN -> {
                final ItemStack hand = player.inventory.getItemStack();
                if (this.getPowerSource() == null || !itemsVisible || hand == null) {
                    return;
                }

                this.placeSingle(storage, hand, player);
            }
            case MOVE_REGION -> {
                if (this.getPowerSource() == null || slotKey == null) return;

                final int maxSize = slotKey.getReadonlyStack().getMaxStackSize();
                final InventoryAdaptor adaptor = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);
                while (true) {
                    final long available = storage
                            .extract(slotKey, maxSize, Actionable.SIMULATE, this.getActionSource());
                    if (available <= 0) break;

                    final ItemStack overflow = adaptor.simulateAdd(slotKey.toStack(available));
                    final long toMove = available - (overflow == null ? 0 : overflow.stackSize);
                    if (toMove <= 0) break;

                    final long extracted = this.poweredExtract(storage, slotKey, toMove);
                    if (extracted <= 0) break;
                    adaptor.addItems(slotKey.toStack(extracted));
                }
            }
            case CREATIVE_DUPLICATE -> {
                if (player.capabilities.isCreativeMode && slotKey != null) {
                    player.inventory.setItemStack(slotKey.toStack(slotKey.getReadonlyStack().getMaxStackSize()));
                    this.updateHeld(player);
                }
            }
            case DRAIN_SINGLE_CONTAINER, DRAIN_CONTAINERS -> {
                final IEnergySource energy = this.getPowerSource();
                if (energy == null) return;

                ContainerTransfer.drainInto(
                        ItemSlotAccess.carried(player, () -> this.updateHeld(player)),
                        storage,
                        energy,
                        this.getActionSource(),
                        key -> this.isVisible(key.getType()),
                        action == MonitorableAction.DRAIN_SINGLE_CONTAINER ? 1 : Integer.MAX_VALUE,
                        false,
                        Actionable.MODULATE);
            }
            case FILL_SINGLE_CONTAINER, FILL_CONTAINERS -> {
                final IEnergySource energy = this.getPowerSource();
                final IAEStack<?> target = this.getTargetStack();
                if (energy == null || target == null || !this.isVisible(target.getKey().getType())) return;

                ContainerTransfer.fillFrom(
                        ItemSlotAccess.carried(player, () -> this.updateHeld(player)),
                        storage,
                        energy,
                        this.getActionSource(),
                        target.getKey(),
                        action == MonitorableAction.FILL_SINGLE_CONTAINER ? 1 : Integer.MAX_VALUE,
                        Actionable.MODULATE);
            }
            case CONTAINER_QUICK_TRANSFER -> {
                final IEnergySource energy = this.getPowerSource();
                if (custom < 0 || custom >= this.inventorySlots.size() || energy == null) return;

                final Slot slot = this.inventorySlots.get(custom);
                if (!(slot instanceof AppEngSlot appEngSlot) || !appEngSlot.isPlayerSide()) return;

                // Only transfer when the whole stack can be emptied.
                ContainerTransfer.drainInto(
                        ItemSlotAccess.slot(player, slot),
                        storage,
                        energy,
                        this.getActionSource(),
                        key -> this.isVisible(key.getType()),
                        Integer.MAX_VALUE,
                        true,
                        Actionable.MODULATE);
            }
        }
    }

    private void placeSingle(final MEStorage storage, final ItemStack hand, final EntityPlayerMP player) {
        if (this.poweredInsert(storage, AEItemKey.of(hand), 1) > 0) {
            hand.stackSize--;
            if (hand.stackSize <= 0) {
                player.inventory.setItemStack(null);
            }
            this.updateHeld(player);
        }
    }

    protected void pickupStoredItems(AEItemKey key, EntityPlayerMP player, MEStorage storage) {
        final long extracted = this.poweredExtract(storage, key, key.getReadonlyStack().getMaxStackSize());
        player.inventory.setItemStack(extracted > 0 ? key.toStack(extracted) : null);
        this.updateHeld(player);
    }

    protected void splitStoredItems(AEItemKey key, EntityPlayerMP player, MEStorage storage) {
        final int maxSize = key.getReadonlyStack().getMaxStackSize();
        final long available = storage.extract(key, maxSize, Actionable.SIMULATE, this.getActionSource());

        final long extracted = available > 0 ? this.poweredExtract(storage, key, (available + 1) >> 1) : 0;

        player.inventory.setItemStack(extracted > 0 ? key.toStack(extracted) : null);
        this.updateHeld(player);
    }

    private long poweredInsert(final MEStorage storage, final AEKey key, final long amount) {
        return StorageHelper.poweredInsert(
                this.getPowerSource(),
                storage,
                key,
                amount,
                this.getActionSource(),
                Actionable.MODULATE);
    }

    private long poweredExtract(final MEStorage storage, final AEKey key, final long amount) {
        return StorageHelper.poweredExtract(
                this.getPowerSource(),
                storage,
                key,
                amount,
                this.getActionSource(),
                Actionable.MODULATE);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int idx) {
        if (Platform.isClient()) {
            return null;
        }

        final AppEngSlot clickSlot = (AppEngSlot) this.inventorySlots.get(idx); // require AE SLots!

        if (!this.isValidSrcSlotForTransfer(clickSlot)) {
            return null;
        }

        ItemStack result = super.transferStackInSlot(p, idx);

        if (result == null && clickSlot != null && clickSlot.getHasStack() && clickSlot.isPlayerSide()) {
            ItemStack tis = clickSlot.getStack();
            tis = this.shiftStoreItem(tis);
            clickSlot.putStack(tis);
            this.detectAndSendChanges();
        }

        return null;
    }

    protected ItemStack shiftStoreItem(@NonNull final ItemStack input) {
        if (this.getPowerSource() == null) return input;

        if (input.getItem() instanceof ItemMEStackPacket) {
            final IAEStack<?> tempAes = ItemMEStackPacket.toAEStack(input);
            if (tempAes == null) return null;
            if (!this.isVisible(tempAes.getKey().getType())) return input;

            final long leftover = tempAes.getStackSize()
                    - this.poweredInsert(this.getStorage(), tempAes.getKey(), tempAes.getStackSize());
            return leftover > 0 ? ItemMEStackPacket.create(tempAes.getKey(), leftover) : null;
        }

        if (!this.isVisible(AEKeyType.items())) {
            return input;
        }

        final long inserted = this.poweredInsert(this.getStorage(), AEItemKey.of(input), input.stackSize);
        return StorageHelper.notInserted(input, inserted);
    }

    public void saveSearchString(final String searchString) {
        this.savedSearchSync.set(searchString);
        this.host.saveSearchString(searchString, getInventoryPlayer().player);
    }

    public String getSavedSearchString() {
        return this.savedSearchSync.get();
    }
}
