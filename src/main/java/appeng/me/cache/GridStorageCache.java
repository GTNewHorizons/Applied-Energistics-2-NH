/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.me.cache;

import static appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE;
import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.gtnhlib.util.map.ItemStackMap;

import appeng.api.config.FuzzyMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridStorage;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStackWatcher;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.networking.storage.IStorageAmountWatcher;
import appeng.api.networking.storage.IStorageAmountWatcherHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyTypeFilter;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.AmountVisitor;
import appeng.api.storage.ICellCacheRegistry;
import appeng.api.storage.ICellContainer;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.StorageCandidateQuery;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.core.AEConfig;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.tile.storage.TileChest;
import appeng.tile.storage.TileDrive;
import appeng.util.IterationCounter;

public class GridStorageCache implements IStorageGrid {

    private final IGrid myGrid;
    private final HashSet<ICellProvider> activeCellProviders = new HashSet<>();
    private final HashSet<ICellProvider> inactiveCellProviders = new HashSet<>();
    private final Map<AEKey, List<StackWatcher>> stackWatchersByKey = new HashMap<>();
    private final List<StackWatcher> allKeyStackWatchers = new ArrayList<>();
    private final Map<IAEStackType<?>, NetworkMonitor<?>> monitors = new IdentityHashMap<>();
    private final Map<IAEStackType<?>, NetworkInventoryHandler<?>> inventoryHandlers = new IdentityHashMap<>();
    private final HashMap<IGridNode, StackWatcher> watchers = new HashMap<>();
    private final HashMap<IGridNode, AmountWatcher> amountWatchers = new HashMap<>();
    private final Set<AmountWatcher> dirtyAmountWatchers = new LinkedHashSet<>();
    private double itemBytesTotal;
    private double itemBytesUsed;
    private long itemTypesTotal;
    private long itemTypesUsed;
    private long itemCellG;
    private long itemCellB;
    private long itemCellO;
    private long itemCellR;
    private long itemCellCount;
    private double fluidBytesTotal;
    private double fluidBytesUsed;
    private long fluidTypesTotal;
    private long fluidTypesUsed;
    private long fluidCellG;
    private long fluidCellB;
    private long fluidCellO;
    private long fluidCellR;
    private long fluidCellCount;
    private double essentiaBytesTotal;
    private double essentiaBytesUsed;
    private long essentiaTypesTotal;
    private long essentiaTypesUsed;
    private long essentiaCellG;
    private long essentiaCellB;
    private long essentiaCellO;
    private long essentiaCellR;
    private long essentiaCellCount;
    private int ticksCount;
    private int networkBytesUpdateFrequency;

    private final ItemStackMap<Integer> itemCells = new ItemStackMap<>();
    private final ItemStackMap<Integer> fluidCells = new ItemStackMap<>();
    private final ItemStackMap<Integer> essentiaCells = new ItemStackMap<>();

    private static final int CELL_GREEN = 1;
    private static final int CELL_BLUE = 2;
    private static final int CELL_ORANGE = 3;
    private static final int CELL_RED = 4;

    public GridStorageCache(final IGrid g) {
        this.myGrid = g;
        this.networkBytesUpdateFrequency = (int) (AEConfig.instance.networkBytesUpdateFrequency * 20);
        this.ticksCount = this.networkBytesUpdateFrequency;

        for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
            this.monitors.put(type, new NetworkMonitor<>(this, type));
        }
    }

    @Override
    public void onUpdateTick() {
        for (NetworkMonitor<?> monitor : this.monitors.values()) {
            monitor.onTick();
        }

        if (!this.dirtyAmountWatchers.isEmpty()) {
            final List<AmountWatcher> dirty = new ArrayList<>(this.dirtyAmountWatchers);
            this.dirtyAmountWatchers.clear();
            for (AmountWatcher watcher : dirty) {
                watcher.refresh();
            }
        }

        // update every 1s by default
        if (this.ticksCount < this.networkBytesUpdateFrequency) {
            this.ticksCount++;
        } else {
            this.ticksCount = 0;
            this.updateBytesInfo();
        }
    }

    @Override
    public void removeNode(final IGridNode node, final IGridHost machine) {
        if (machine instanceof ICellContainer cc) {
            final CellChangeTracker tracker = new CellChangeTracker();

            this.removeCellProvider(cc, tracker);
            this.inactiveCellProviders.remove(cc);
            this.getGrid().postEvent(new MENetworkCellArrayUpdate());

            tracker.applyChanges();
        }

        if (machine instanceof IStackWatcherHost) {
            final StackWatcher watcher = this.watchers.remove(node);

            if (watcher != null) {
                watcher.clear();
            }
        }

        if (machine instanceof IStorageAmountWatcherHost) {
            final AmountWatcher watcher = this.amountWatchers.remove(node);

            if (watcher != null) {
                watcher.clear();
            }
        }
    }

    @Override
    public void addNode(final IGridNode node, final IGridHost machine) {
        if (machine instanceof ICellContainer cc) {
            this.inactiveCellProviders.add(cc);

            this.getGrid().postEvent(new MENetworkCellArrayUpdate());

            if (node.isActive()) {
                final CellChangeTracker tracker = new CellChangeTracker();

                this.addCellProvider(cc, tracker);
                tracker.applyChanges();
            }
        }

        if (machine instanceof IStackWatcherHost swh) {
            final StackWatcher watcher = new StackWatcher(swh);
            this.watchers.put(node, watcher);
            swh.updateWatcher(watcher);
        }

        if (machine instanceof IStorageAmountWatcherHost awh) {
            final AmountWatcher watcher = new AmountWatcher(awh);
            this.amountWatchers.put(node, watcher);
            awh.updateWatcher(watcher);
        }
    }

    @Override
    public void onSplit(final IGridStorage storageB) {}

    @Override
    public void onJoin(final IGridStorage storageB) {}

    @Override
    public void populateGridStorage(final IGridStorage storage) {}

    private CellChangeTracker addCellProvider(final ICellProvider cc, final CellChangeTracker tracker) {
        if (this.inactiveCellProviders.contains(cc)) {
            this.inactiveCellProviders.remove(cc);
            this.activeCellProviders.add(cc);

            BaseActionSource actionSrc = new BaseActionSource();
            if (cc instanceof IActionHost) {
                actionSrc = new MachineSource((IActionHost) cc);
            }

            for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
                for (final IMEInventoryHandler<?> h : cc.getCellArray(type)) {
                    tracker.postChanges(type, 1, h, actionSrc);
                }
            }
        }

        return tracker;
    }

    private CellChangeTracker removeCellProvider(final ICellProvider cc, final CellChangeTracker tracker) {
        if (this.activeCellProviders.contains(cc)) {
            this.activeCellProviders.remove(cc);
            this.inactiveCellProviders.add(cc);

            BaseActionSource actionSrc = new BaseActionSource();

            if (cc instanceof IActionHost) {
                actionSrc = new MachineSource((IActionHost) cc);
            }

            for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
                for (final IMEInventoryHandler<?> h : cc.getCellArray(type)) {
                    tracker.postChanges(type, -1, h, actionSrc);
                }
            }
        }

        return tracker;
    }

    @MENetworkEventSubscribe
    public void cellUpdate(final MENetworkCellArrayUpdate ev) {
        this.setMonitorsLocked(true);
        try {
            for (IAEStackType<?> type : inventoryHandlers.keySet()) {
                this.inventoryHandlers.put(type, null);
            }

            final LinkedList<ICellProvider> ll = new LinkedList<>();
            ll.addAll(this.inactiveCellProviders);
            ll.addAll(this.activeCellProviders);

            final CellChangeTracker tracker = new CellChangeTracker();

            for (final ICellProvider cc : ll) {
                boolean active = true;

                if (cc instanceof IActionHost) {
                    final IGridNode node = ((IActionHost) cc).getActionableNode();
                    active = node != null && node.isActive();
                }

                if (active) {
                    this.addCellProvider(cc, tracker);
                } else {
                    this.removeCellProvider(cc, tracker);
                }
            }

            for (NetworkMonitor<?> monitor : this.monitors.values()) {
                monitor.forceUpdate();
            }
            this.dirtyAmountWatchers.addAll(this.amountWatchers.values());

            tracker.applyChanges();
        } finally {
            this.setMonitorsLocked(false);
        }
    }

    private void setMonitorsLocked(final boolean locked) {
        for (final NetworkMonitor<?> monitor : this.monitors.values()) {
            monitor.setLocked(locked);
        }
    }

    private void postChangesToNetwork(final IAEStackType<?> type, final int upOrDown, final IItemList availableItems,
            final BaseActionSource src) {
        this.monitors.get(type).postChange(upOrDown > 0, availableItems, src);
    }

    private void buildNetworkStorage(final IAEStackType<?> type) {
        final SecurityCache security = this.getGrid().getCache(ISecurityGrid.class);

        final NetworkInventoryHandler handler = new NetworkInventoryHandler<>(type, security);
        for (final ICellProvider cc : this.activeCellProviders) {
            for (final IMEInventoryHandler<?> h : cc.getCellArray(type)) {
                handler.addNewStorage(h);
            }
        }
        this.inventoryHandlers.put(type, handler);
    }

    IMEInventoryHandler<?> getInventoryHandler(IAEStackType<?> type) {
        if (this.inventoryHandlers.get(type) == null) {
            this.buildNetworkStorage(type);
        }
        return this.inventoryHandlers.get(type);
    }

    @Override
    public void postAlterationOfStoredItems(IAEStackType<?> type, Iterable<? extends IAEStack<?>> input,
            BaseActionSource src) {
        this.monitors.get(type).postChange(true, (Iterable<IAEStack<?>>) input, src);
    }

    @Override
    public void registerCellProvider(final ICellProvider provider) {
        this.inactiveCellProviders.add(provider);
        this.addCellProvider(provider, new CellChangeTracker()).applyChanges();
    }

    @Override
    public void unregisterCellProvider(final ICellProvider provider) {
        this.removeCellProvider(provider, new CellChangeTracker()).applyChanges();
        this.inactiveCellProviders.remove(provider);
    }

    @Override
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void forEachStoredCandidate(StorageCandidateQuery query, AmountVisitor visitor) {
        final List<GenericStack> candidates = new ArrayList<>();
        final AEKey fuzzyKey = query.fuzzyKey();
        final FuzzyMode fuzzyMode = query.fuzzyMode();
        if (fuzzyKey != null && fuzzyMode != null) {
            final IAEStack<?> request = fuzzyKey.toAEStack(1);
            final NetworkMonitor monitor = this.monitors.get(request.getStackType());
            if (monitor != null) {
                final Collection<IAEStack<?>> found = monitor.getHandler()
                        .getSortedFuzzyItems(new ArrayList<>(), request, fuzzyMode, IterationCounter.fetchNewId());
                for (IAEStack<?> stack : found) {
                    if (stack.getStackSize() > 0 && query.matches(stack.getKey())) {
                        candidates.add(new GenericStack(stack.getKey(), stack.getStackSize()));
                    }
                }
            }
        } else {
            this.getInventory().forEachAmount((key, amount) -> {
                if (query.matches(key)) {
                    candidates.add(new GenericStack(key, amount));
                }
            });
        }
        for (GenericStack candidate : candidates) {
            if (!visitor.visit(candidate.getKey(), candidate.getAmount())) {
                return;
            }
        }
    }

    @Override
    public IMEMonitor<IAEItemStack> getItemInventory() {
        return (IMEMonitor<IAEItemStack>) this.monitors.get(ITEM_STACK_TYPE);
    }

    @Override
    public IMEMonitor<IAEFluidStack> getFluidInventory() {
        return (IMEMonitor<IAEFluidStack>) this.monitors.get(FLUID_STACK_TYPE);
    }

    @Override
    public @Nullable IMEMonitor<?> getMEMonitor(@NonNull IAEStackType<?> type) {
        return this.monitors.get(type);
    }

    /**
     * Marks the amount watchers affected by {@code key} and notifies the stack watchers of it. {@code amount} is only
     * evaluated when a stack watcher is notified.
     */
    void postStackChange(AEKey key, LongSupplier amount) {
        for (AmountWatcher watcher : this.amountWatchers.values()) {
            if (watcher.affectedBy.test(key)) {
                this.dirtyAmountWatchers.add(watcher);
            }
        }

        final List<StackWatcher> watching = this.stackWatchersByKey.get(key);
        if (watching == null && this.allKeyStackWatchers.isEmpty()) {
            return;
        }
        final Set<StackWatcher> targets = new LinkedHashSet<>(this.allKeyStackWatchers);
        if (watching != null) {
            targets.addAll(watching);
        }
        final long current = amount.getAsLong();
        for (StackWatcher watcher : targets) {
            watcher.host.onStackChange(key, current);
        }
    }

    @Override
    public IStackWatcher createStackWatcher(IStackWatcherHost host) {
        final StackWatcher watcher = new StackWatcher(host);
        host.updateWatcher(watcher);
        return watcher;
    }

    @Override
    public void destroyStackWatcher(IStackWatcher watcher) {
        watcher.clear();
    }

    @Override
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public long getFuzzyStoredAmount(AEKey key, FuzzyMode mode) {
        final IAEStack<?> request = key.toAEStack(1);
        final NetworkMonitor monitor = this.monitors.get(request.getStackType());
        if (monitor == null) {
            return 0;
        }
        long total = 0;
        for (Object stack : monitor.getStorageList().findFuzzy(request, mode)) {
            total = addSaturated(total, ((IAEStack<?>) stack).getStackSize());
        }
        return total;
    }

    @Override
    public long getTypeStoredAmount(AEKeyTypeFilter types) {
        final long[] total = new long[1];
        this.getInventory().forEachAmount((key, amount) -> {
            if (types.matches(key)) {
                total[0] = addSaturated(total[0], amount);
            }
        });
        return total[0];
    }

    private static long addSaturated(long a, long b) {
        final long sum = a + b;
        return sum < 0 ? Long.MAX_VALUE : sum;
    }

    private final class AmountWatcher implements IStorageAmountWatcher {

        private final IStorageAmountWatcherHost host;
        private Predicate<AEKey> affectedBy = key -> false;
        private @Nullable LongSupplier query;
        private long lastAmount;

        private AmountWatcher(IStorageAmountWatcherHost host) {
            this.host = host;
        }

        @Override
        public long watchExactAmount(AEKey key) {
            return this.watch(key::equals, () -> getInventory().getAmount(key));
        }

        @Override
        public long watchFuzzyAmount(AEKey key, FuzzyMode mode) {
            return this.watch(changed -> key.fuzzyEquals(changed, mode), () -> getFuzzyStoredAmount(key, mode));
        }

        @Override
        public long watchTypeAmount(AEKeyTypeFilter types) {
            final AEKeyTypeFilter filter = new AEKeyTypeFilter(types);
            return this.watch(filter::matches, () -> getTypeStoredAmount(filter));
        }

        private long watch(Predicate<AEKey> affectedBy, LongSupplier query) {
            this.affectedBy = affectedBy;
            this.query = query;
            this.lastAmount = query.getAsLong();
            dirtyAmountWatchers.remove(this);
            return this.lastAmount;
        }

        @Override
        public void clear() {
            this.affectedBy = key -> false;
            this.query = null;
            dirtyAmountWatchers.remove(this);
        }

        private void refresh() {
            final LongSupplier query = this.query;
            if (query == null) {
                return;
            }
            final long amount = query.getAsLong();
            if (amount != this.lastAmount) {
                this.lastAmount = amount;
                this.host.onAmountChange(amount);
            }
        }
    }

    private final class StackWatcher implements IStackWatcher {

        private final IStackWatcherHost host;
        private final Set<AEKey> keys = new HashSet<>();

        private StackWatcher(IStackWatcherHost host) {
            this.host = host;
        }

        @Override
        public void watch(AEKey key) {
            if (this.keys.add(key)) {
                stackWatchersByKey.computeIfAbsent(key, k -> new ArrayList<>(1)).add(this);
            }
        }

        @Override
        public void unwatch(AEKey key) {
            if (this.keys.remove(key)) {
                this.removeFromIndex(key);
            }
        }

        @Override
        public void watchAll(boolean enabled) {
            if (enabled) {
                if (!allKeyStackWatchers.contains(this)) {
                    allKeyStackWatchers.add(this);
                }
            } else {
                allKeyStackWatchers.remove(this);
            }
        }

        @Override
        public void clear() {
            for (AEKey key : this.keys) {
                this.removeFromIndex(key);
            }
            this.keys.clear();
            allKeyStackWatchers.remove(this);
        }

        private void removeFromIndex(AEKey key) {
            final List<StackWatcher> watching = stackWatchersByKey.get(key);
            watching.remove(this);
            if (watching.isEmpty()) {
                stackWatchersByKey.remove(key);
            }
        }
    }

    IGrid getGrid() {
        return this.myGrid;
    }

    private class CellChangeTrackerRecord {

        final IAEStackType<?> type;
        final int up_or_down;
        final IItemList list;
        final BaseActionSource src;

        public CellChangeTrackerRecord(final IAEStackType<?> type, final int i,
                final IMEInventoryHandler<? extends IAEStack> h, final BaseActionSource actionSrc) {
            this.type = type;
            this.up_or_down = i;
            this.src = actionSrc;

            this.list = h.getAvailableItems((IItemList) type.createList(), IterationCounter.fetchNewId());
        }

        public void applyChanges() {
            GridStorageCache.this.postChangesToNetwork(this.type, this.up_or_down, this.list, this.src);
        }
    }

    private class CellChangeTracker {

        final List<CellChangeTrackerRecord> data = new LinkedList<>();

        public void postChanges(final IAEStackType<?> type, final int i,
                final IMEInventoryHandler<? extends IAEStack> h, final BaseActionSource actionSrc) {
            this.data.add(new CellChangeTrackerRecord(type, i, h, actionSrc));
        }

        public void applyChanges() {
            for (final CellChangeTrackerRecord rec : this.data) {
                rec.applyChanges();
            }
        }
    }

    private void updateItemCellStatus(final double bytesTotalToAdd, final double bytesUsedToAdd, final int cellStatus,
            final double typesTotalToAdd, final double typesUsedToAdd) {
        this.itemBytesTotal += bytesTotalToAdd;
        this.itemBytesUsed += bytesUsedToAdd;
        switch (cellStatus) {
            case CELL_GREEN -> itemCellG++;
            case CELL_BLUE -> itemCellB++;
            case CELL_ORANGE -> itemCellO++;
            case CELL_RED -> itemCellR++;
        }
        this.itemTypesTotal += typesTotalToAdd;
        this.itemTypesUsed += typesUsedToAdd;
        this.itemCellCount++;
    }

    private void updateFluidCellStatus(final double bytesTotalToAdd, final double bytesUsedToAdd, final int cellStatus,
            final double typesTotalToAdd, final double typesUsedToAdd) {
        this.fluidBytesTotal += bytesTotalToAdd;
        this.fluidBytesUsed += bytesUsedToAdd;
        switch (cellStatus) {
            case CELL_GREEN -> fluidCellG++;
            case CELL_BLUE -> fluidCellB++;
            case CELL_ORANGE -> fluidCellO++;
            case CELL_RED -> fluidCellR++;
        }
        this.fluidTypesTotal += typesTotalToAdd;
        this.fluidTypesUsed += typesUsedToAdd;
        this.fluidCellCount++;
    }

    private void updateEssentiaCellStatus(final double bytesTotalToAdd, final double bytesUsedToAdd,
            final int cellStatus, final double typesTotalToAdd, final double typesUsedToAdd) {
        this.essentiaBytesTotal += bytesTotalToAdd;
        this.essentiaBytesUsed += bytesUsedToAdd;
        switch (cellStatus) {
            case CELL_GREEN -> essentiaCellG++;
            case CELL_BLUE -> essentiaCellB++;
            case CELL_ORANGE -> essentiaCellO++;
            case CELL_RED -> essentiaCellR++;
        }
        this.essentiaTypesTotal += typesTotalToAdd;
        this.essentiaTypesUsed += typesUsedToAdd;
        this.essentiaCellCount++;
    }

    private void updateCellsStatusFromRegistry(final ICellCacheRegistry iccr, final ItemStack newCellStack) {
        final long reportedTotalTypes = iccr.getTotalTypes();
        // Void cells are the only cells with a maximum type count; revisit this if a finite cell ever uses one.
        final boolean isVoidCell = reportedTotalTypes == Integer.MAX_VALUE || reportedTotalTypes == Long.MAX_VALUE;
        final long totalTypes = isVoidCell ? 0 : reportedTotalTypes;
        final long usedTypes = isVoidCell ? 0 : iccr.getUsedTypes();

        switch (iccr.getCellType()) {
            case ITEM -> {
                this.updateItemCellStatus(
                        iccr.getTotalBytes(),
                        iccr.getUsedBytes(),
                        iccr.getCellStatus(),
                        totalTypes,
                        usedTypes);
                this.putItemStackIntoMap(itemCells, newCellStack, iccr.getCellStatus());
            }
            case FLUID -> {
                this.updateFluidCellStatus(
                        iccr.getTotalBytes(),
                        iccr.getUsedBytes(),
                        iccr.getCellStatus(),
                        totalTypes,
                        usedTypes);
                this.putItemStackIntoMap(fluidCells, newCellStack, iccr.getCellStatus());
            }
            case ESSENTIA -> {
                this.updateEssentiaCellStatus(
                        iccr.getTotalBytes(),
                        iccr.getUsedBytes(),
                        iccr.getCellStatus(),
                        totalTypes,
                        usedTypes);
                this.putItemStackIntoMap(essentiaCells, newCellStack, iccr.getCellStatus());
            }
        }
    }

    private void updateBytesInfo() {
        this.resetCellInfo();
        try {
            for (ICellProvider icp : this.activeCellProviders) {
                if (icp instanceof TileDrive td) {
                    for (int index = 0; index < td.getCellCount(); index++) {
                        MEInventoryHandler<IAEItemStack> cellInv = td.getCellInvBySlot(index);

                        if (cellInv != null && cellInv.getInternal() instanceof ICellCacheRegistry iccr
                                && iccr.canGetInv()) {
                            ItemStack stack = td.getStackInSlot(index);
                            this.updateCellsStatusFromRegistry(iccr, stack);
                        }

                    }

                } else if (icp instanceof TileChest tc) {

                    // Check if chest is empty
                    ItemStack stack = tc.getStackInSlot(1);
                    if (stack == null) continue;

                    IMEInventoryHandler<?> handler = null;
                    for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
                        handler = tc.getInternalHandler(type);
                        if (handler != null) {
                            break;
                        }
                    }

                    if (handler instanceof ICellCacheRegistry iccr && iccr.canGetInv()) {
                        this.updateCellsStatusFromRegistry(iccr, stack);
                    }
                }
            }
        } catch (Exception e) {
            // XD Normally won't be here, just normally..
        }
    }

    private void putItemStackIntoMap(final ItemStackMap<Integer> map, final ItemStack stack, final int cellStatus) {
        ItemStack newStack = new ItemStack(stack.getItem(), 1, stack.getItemDamage());
        if (map.computeIfPresent(newStack, (currentStack, stackCount) -> stackCount + 1) == null) {
            map.put(newStack, 1);
        }
    }

    public Set<ICellProvider> getActiveCellProviders() {
        return Collections.unmodifiableSet(this.activeCellProviders);
    }

    private void resetCellInfo() {
        this.itemBytesTotal = 0;
        this.itemBytesUsed = 0;
        this.itemTypesTotal = 0;
        this.itemTypesUsed = 0;
        this.itemCellG = 0;
        this.itemCellB = 0;
        this.itemCellO = 0;
        this.itemCellR = 0;
        this.itemCellCount = 0;
        this.fluidBytesTotal = 0;
        this.fluidBytesUsed = 0;
        this.fluidTypesTotal = 0;
        this.fluidTypesUsed = 0;
        this.fluidCellG = 0;
        this.fluidCellB = 0;
        this.fluidCellO = 0;
        this.fluidCellR = 0;
        this.fluidCellCount = 0;
        this.essentiaBytesTotal = 0;
        this.essentiaBytesUsed = 0;
        this.essentiaTypesTotal = 0;
        this.essentiaTypesUsed = 0;
        this.essentiaCellG = 0;
        this.essentiaCellB = 0;
        this.essentiaCellO = 0;
        this.essentiaCellR = 0;
        this.essentiaCellCount = 0;

        this.itemCells.clear();
        this.fluidCells.clear();
        this.essentiaCells.clear();
    }

    public ItemStackMap<Integer> getItemCells() {
        return itemCells;
    }

    public ItemStackMap<Integer> getFluidCells() {
        return fluidCells;
    }

    public ItemStackMap<Integer> getEssentiaCells() {
        return essentiaCells;
    }

    public double getItemBytesTotal() {
        return itemBytesTotal;
    }

    public double getItemBytesUsed() {
        return itemBytesUsed;
    }

    public long getItemTypesTotal() {
        return itemTypesTotal;
    }

    public long getItemTypesUsed() {
        return itemTypesUsed;
    }

    public long getItemCellG() {
        return itemCellG;
    }

    public long getItemCellB() {
        return itemCellB;
    }

    public long getItemCellO() {
        return itemCellO;
    }

    public long getItemCellR() {
        return itemCellR;
    }

    public long getItemCellCount() {
        return itemCellCount;
    }

    public double getFluidBytesTotal() {
        return fluidBytesTotal;
    }

    public double getFluidBytesUsed() {
        return fluidBytesUsed;
    }

    public long getFluidTypesTotal() {
        return fluidTypesTotal;
    }

    public long getFluidTypesUsed() {
        return fluidTypesUsed;
    }

    public long getFluidCellG() {
        return fluidCellG;
    }

    public long getFluidCellB() {
        return fluidCellB;
    }

    public long getFluidCellO() {
        return fluidCellO;
    }

    public long getFluidCellR() {
        return fluidCellR;
    }

    public long getFluidCellCount() {
        return fluidCellCount;
    }

    public double getEssentiaBytesTotal() {
        return essentiaBytesTotal;
    }

    public double getEssentiaBytesUsed() {
        return essentiaBytesUsed;
    }

    public long getEssentiaTypesTotal() {
        return essentiaTypesTotal;
    }

    public long getEssentiaTypesUsed() {
        return essentiaTypesUsed;
    }

    public long getEssentiaCellG() {
        return essentiaCellG;
    }

    public long getEssentiaCellB() {
        return essentiaCellB;
    }

    public long getEssentiaCellO() {
        return essentiaCellO;
    }

    public long getEssentiaCellR() {
        return essentiaCellR;
    }

    public long getEssentiaCellCount() {
        return essentiaCellCount;
    }
}
