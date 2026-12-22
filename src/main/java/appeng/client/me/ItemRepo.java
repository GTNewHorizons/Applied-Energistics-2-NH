/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.client.me;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.google.common.annotations.VisibleForTesting;

import appeng.api.AEApi;
import appeng.api.config.SearchBoxMode;
import appeng.api.config.Settings;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.IItemDisplayRegistry;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IDisplayRepo;
import appeng.client.api.AEKeyRendering;
import appeng.client.gui.widgets.IScrollSource;
import appeng.client.gui.widgets.ISortSource;
import appeng.container.implementations.TerminalInventoryEntry;
import appeng.core.AEConfig;
import appeng.integration.modules.NEI;
import appeng.items.contents.TerminalPins;
import appeng.items.storage.ItemViewCell;
import appeng.me.cache.ItemFlowGridCache.FlowRate;
import appeng.util.ItemSorters;
import appeng.util.item.OreHelper;
import appeng.util.item.OreReference;
import appeng.util.partitionlist.IPartitionList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;

public class ItemRepo implements IDisplayRepo {

    private static final int SORT_KEY_PRUNE_FLOOR = 256;

    private final Object2ObjectOpenHashMap<AEKey, Entry> entries = new Object2ObjectOpenHashMap<>();
    private final Long2ObjectMap<AEKey> keysBySerial = new Long2ObjectOpenHashMap<>();
    private List<AEKey> craftingPins = Collections.emptyList();
    private @Nullable AEKey[] playerPins = new AEKey[TerminalPins.PLAYER_SLOTS];
    private int visibleCraftingRows = 0;
    private int visiblePlayerRows = 0;
    private final ArrayList<AEKey> view = new ArrayList<>();
    private final IScrollSource src;
    private final ISortSource sortSrc;

    private int rowSize = 9;

    private String searchString = "";
    private Map<AEKey, Boolean> searchCache = new WeakHashMap<>();
    private Map<AEKey, FlowRate> flowRates = Collections.emptyMap();
    private @Nullable IPartitionList myPartitionList;
    private boolean hasPower;
    private boolean paused = false;
    private Object2ObjectOpenHashMap<AEKey, SortKey> sortKeys = new Object2ObjectOpenHashMap<>();
    private final Comparator<AEKey> sortByName = ItemSorters.sortByName(this::getSortKey, k -> k.name);
    private final Comparator<AEKey> sortByMod = ItemSorters.sortByMod(this::getSortKey, SortKey::getModId, k -> k.name);
    private final Comparator<AEKey> sortBySize = ItemSorters.sortBySize(this::getStoredAmount);
    private boolean viewStale;
    private boolean sizesChanged;
    private boolean flowRatesChanged;

    public ItemRepo(final IScrollSource src, final ISortSource sortSrc) {
        this.src = src;
        this.sortSrc = sortSrc;
    }

    @Override
    public void setPins(List<AEKey> craftingPins, @Nullable AEKey[] playerPins) {
        this.craftingPins = craftingPins;
        this.playerPins = playerPins;
        updateView();
    }

    @Override
    public void setVisiblePinRows(int craftingRows, int playerRows) {
        if (this.visibleCraftingRows != craftingRows || this.visiblePlayerRows != playerRows) {
            this.visibleCraftingRows = craftingRows;
            this.visiblePlayerRows = playerRows;
            updateView();
        }
    }

    /** Returns only pins in currently visible rows, so items in reduced rows show in main inventory. */
    private Set<AEKey> getVisiblePins(boolean includeCrafting, boolean includePlayer) {
        final Set<AEKey> visiblePins = new ObjectOpenHashSet<>();

        if (includeCrafting) {
            visiblePins
                    .addAll(this.craftingPins.subList(0, Math.min(visibleCraftingRows * 9, this.craftingPins.size())));
        }

        if (includePlayer) {
            for (int i = 0; i < Math.min(visiblePlayerRows * 9, this.playerPins.length); i++) {
                final AEKey pin = this.playerPins[i];
                if (pin != null) visiblePins.add(pin);
            }
        }

        return visiblePins;
    }

    @Override
    public @Nullable IAEStack<?> getCraftingPin(int index) {
        return index >= 0 && index < this.craftingPins.size() ? this.toStack(this.craftingPins.get(index), false)
                : null;
    }

    @Override
    public @Nullable IAEStack<?> getPlayerPin(int index) {
        if (index < 0 || index >= this.playerPins.length) return null;
        final AEKey pin = this.playerPins[index];
        return pin == null ? null : this.toStack(pin, false);
    }

    public @Nullable AEKey getReferenceKey(int idx) {
        idx += this.src.getCurrentScroll() * this.rowSize;
        return idx >= 0 && idx < this.view.size() ? this.view.get(idx) : null;
    }

    @Override
    public IAEStack<?> getReferenceStack(int idx) {
        final AEKey key = this.getReferenceKey(idx);
        return key == null ? null : this.toStack(key, this.sortSrc.getSortDisplay() == ViewItems.CRAFTABLE);
    }

    private IAEStack<?> toStack(AEKey key, boolean withoutAmount) {
        final Entry entry = this.entries.get(key);
        final IAEStack<?> stack = key.toAEStack(entry == null || withoutAmount ? 0 : entry.amount);
        stack.setCraftable(entry != null && entry.craftable);
        return stack;
    }

    public long getStoredAmount(AEKey key) {
        final Entry entry = this.entries.get(key);
        return entry == null ? 0 : entry.amount;
    }

    public boolean isCraftable(AEKey key) {
        final Entry entry = this.entries.get(key);
        return entry != null && entry.craftable;
    }

    public void forEachEntry(EntryVisitor visitor) {
        for (Map.Entry<AEKey, Entry> entry : this.entries.object2ObjectEntrySet()) {
            visitor.visit(entry.getKey(), entry.getValue().amount, entry.getValue().craftable);
        }
    }

    public void postTerminalUpdate(final boolean fullUpdate, final Iterable<TerminalInventoryEntry> entries) {
        if (fullUpdate) {
            this.clear();
        }

        for (TerminalInventoryEntry entry : entries) {
            AEKey key = entry.what();
            if (key == null) {
                key = this.keysBySerial.get(entry.serial());
                if (key == null) {
                    continue;
                }
            }

            this.postUpdate(key, entry.storedAmount(), entry.craftable());

            if (entry.isRemoval()) {
                this.keysBySerial.remove(entry.serial());
            } else {
                this.keysBySerial.put(entry.serial(), key);
            }
        }
    }

    @Override
    public void postUpdate(final AEKey key, final long amount, final boolean craftable) {
        final boolean present = amount != 0 || craftable;
        final Entry entry = this.entries.get(key);

        if (entry == null) {
            if (present) {
                this.entries.put(key, new Entry(amount, craftable));
                this.viewStale = true;
            }
            return;
        }

        if (!present) {
            this.entries.remove(key);
            this.viewStale = true;
            return;
        }

        if (entry.craftable != craftable || (entry.amount == 0) != (amount == 0)) {
            this.viewStale = true;
        }
        if (entry.amount != amount) {
            this.sizesChanged = true;
        }
        entry.amount = amount;
        entry.craftable = craftable;
    }

    @Override
    public void setViewCell(final ItemStack[] list) {
        this.myPartitionList = ItemViewCell.createFilter(list);
        this.updateView();
    }

    /** Rebuilds only when a pending update can change visibility or order; returns whether it rebuilt. */
    public boolean updateViewIfChanged() {
        final Enum display = this.sortSrc.getSortDisplay();
        final Enum sortBy = this.sortSrc.getSortBy();
        if (this.viewStale || (this.flowRatesChanged && display == ViewItems.FLOWING)
                || (this.sizesChanged && (sortBy == SortOrder.AMOUNT || sortBy == SortOrder.INVTWEAKS))) {
            this.updateView();
            return true;
        }
        return false;
    }

    @Override
    public void updateView() {
        this.viewStale = false;
        this.sizesChanged = false;
        this.flowRatesChanged = false;
        final Set<AEKey> visiblePins = getVisiblePins(!AEConfig.instance.showCraftingPinsItemsInMainView, true);
        if (this.paused) {
            this.view.removeIf(visiblePins::contains);
            final Set<AEKey> shown = new ObjectOpenHashSet<>(this.view);
            final List<AEKey> added = new ArrayList<>();
            for (AEKey key : this.entries.keySet()) {
                if (!shown.contains(key)) {
                    added.add(key);
                }
            }
            addEntriesToView(added, visiblePins);
        } else {
            this.view.clear();
            this.view.ensureCapacity(this.entries.size());
            addEntriesToView(this.entries.keySet(), visiblePins);
        }

        if (!this.paused) {
            final Enum SortBy = this.sortSrc.getSortBy();
            final Enum SortDir = this.sortSrc.getSortDir();

            ItemSorters.setDirection((appeng.api.config.SortDir) SortDir);

            if (SortBy == SortOrder.MOD) {
                this.view.sort(this.sortByMod);
            } else if (SortBy == SortOrder.AMOUNT) {
                this.view.sort(this.sortBySize);
            } else if (SortBy == SortOrder.INVTWEAKS) {
                this.view.sort(ItemSorters.CONFIG_BASED_SORT_BY_INV_TWEAKS);
            } else {
                this.view.sort(this.sortByName);
            }

            this.pruneSortKeys();
        }
    }

    private void pruneSortKeys() {
        final int live = this.entries.size();
        if (this.sortKeys.size() <= Math.max(SORT_KEY_PRUNE_FLOOR, 2 * live)) return;
        final Object2ObjectOpenHashMap<AEKey, SortKey> kept = new Object2ObjectOpenHashMap<>(live);
        for (final AEKey key : this.entries.keySet()) {
            final SortKey sortKey = this.sortKeys.get(key);
            if (sortKey != null) kept.put(key, sortKey);
        }
        this.sortKeys = kept;
    }

    @VisibleForTesting
    public int getSortKeyCount() {
        return this.sortKeys.size();
    }

    @VisibleForTesting
    public Object peekSortKey(final AEKey key) {
        return this.sortKeys.get(key);
    }

    private SortKey getSortKey(final AEKey key) {
        return this.sortKeys.computeIfAbsent(key, SortKey::new);
    }

    private void addEntriesToView(Iterable<AEKey> keys, Set<AEKey> visiblePins) {
        final Enum viewMode = this.sortSrc.getSortDisplay();
        Reference2BooleanMap<IAEStackType<?>> typeFilters = this.sortSrc.getTypeFilter();
        Predicate<AEKey> keyFilter = null;

        if (!this.searchString.trim().isEmpty()) {
            if (NEI.searchField.existsSearchField()) {
                final Predicate<ItemStack> neiFilter = NEI.searchField.getFilter(this.searchString);
                final Predicate<AEKey> altFilter = getFilter(this.searchString);

                keyFilter = key -> {
                    final ItemStack stack = key.wrapForDisplayOrFilter();
                    return stack == null ? altFilter.test(key) : neiFilter.test(stack);
                };
            } else {
                keyFilter = getFilter(this.searchString);
            }
        }

        IItemDisplayRegistry registry = AEApi.instance().registries().itemDisplay();

        for (AEKey key : keys) {
            if (visiblePins.contains(key)) {
                continue;
            }

            final Entry entry = this.entries.get(key);

            if (viewMode == ViewItems.CRAFTABLE && !entry.craftable) {
                continue;
            }

            if (viewMode == ViewItems.STORED && entry.amount == 0) {
                continue;
            }

            if (this.myPartitionList != null && !this.myPartitionList.isListed(key)) {
                continue;
            }

            if (typeFilters != null && !typeFilters.getBoolean(AEStackTypeRegistry.getType(key.getType().getId())))
                continue;

            if (viewMode == ViewItems.FLOWING && !this.flowRates.containsKey(key)) continue;

            if (key instanceof AEItemKey itemKey) {
                final Item item = itemKey.getItem();
                if (registry.isBlacklisted(item) || registry.isBlacklisted(item.getClass())) {
                    continue;
                }
            }

            if (keyFilter == null || this.searchCache.computeIfAbsent(key, keyFilter::test)) {
                this.view.add(key);
            }
        }
    }

    private Predicate<AEKey> getFilter(String innerSearch) {

        if (innerSearch.isEmpty()) {
            return key -> true;
        }

        final String prefix = innerSearch.substring(0, 1);

        if ("#".equals(prefix)) {
            final Pattern pattern = getPattern(innerSearch.substring(1));
            return key -> pattern.matcher(String.join("\n", AEKeyRendering.getTooltip(key))).find();
        } else if ("@".equals(prefix)) {
            final Pattern pattern = getPattern(innerSearch.substring(1));
            return key -> pattern.matcher(key.getModId()).find();
        } else if ("$".equals(prefix)) {
            final Pattern pattern = getPattern(innerSearch.substring(1));
            return key -> {
                if (key instanceof AEItemKey itemKey) {
                    final OreReference ores = OreHelper.INSTANCE.getReference(itemKey);
                    return ores != null && pattern.matcher(String.join("\n", ores.getEquivalents())).find();
                }
                return false;
            };
        } else {
            final Pattern pattern = getPattern(innerSearch);
            return key -> pattern.matcher(key.getDisplayName()).find()
                    || pattern.matcher(String.join("\n", AEKeyRendering.getTooltip(key))).find();
        }
    }

    private static Pattern getPattern(String search) {
        final int flags = Pattern.MULTILINE | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try {
            return Pattern.compile(search, flags);
        } catch (PatternSyntaxException __) {
            return Pattern.compile(Pattern.quote(search), flags);
        }
    }

    @Override
    public int size() {
        return this.view.size();
    }

    @Override
    public void clear() {
        this.entries.clear();
        this.keysBySerial.clear();
        this.viewStale = true;
    }

    @Override
    public boolean hasPower() {
        return this.hasPower;
    }

    @Override
    public void setPowered(final boolean hasPower) {
        this.hasPower = hasPower;
    }

    @Override
    public int getRowSize() {
        return this.rowSize;
    }

    @Override
    public void setRowSize(final int rowSize) {
        this.rowSize = rowSize;
    }

    @Override
    public String getSearchString() {
        return this.searchString;
    }

    @Override
    public void setSearchString(@NonNull final String searchString) {
        if (!searchString.equals(this.searchString)) {
            this.searchString = searchString;
            this.searchCache.clear();

            if (NEI.searchField.existsSearchField()) {
                final Enum searchMode = AEConfig.instance.settings.getSetting(Settings.SEARCH_MODE);
                if (searchMode == SearchBoxMode.NEI_AUTOSEARCH || searchMode == SearchBoxMode.NEI_MANUAL_SEARCH) {
                    NEI.searchField.setText(this.searchString);
                }
            }
        }

    }

    @Override
    public boolean isPaused() {
        return this.paused;
    }

    @Override
    public void setPaused(boolean paused) {
        if (this.paused != paused) {
            this.paused = paused;

            if (!paused) {
                updateView();
            }
        }
    }

    @Override
    public FlowRate getFlowRate(AEKey what) {
        return this.flowRates.get(what);
    }

    @Override
    public void updateFlowRates(final Map<AEKey, FlowRate> rates) {
        this.flowRates = rates;
        this.flowRatesChanged = true;
    }

    @FunctionalInterface
    public interface EntryVisitor {

        void visit(AEKey key, long amount, boolean craftable);
    }

    private static final class Entry {

        private long amount;
        private boolean craftable;

        private Entry(long amount, boolean craftable) {
            this.amount = amount;
            this.craftable = craftable;
        }
    }

    private static final class SortKey {

        private final AEKey key;
        private final String name;
        private String modId;

        private SortKey(final AEKey key) {
            this.key = key;
            this.name = ItemSorters.getSortName(key);
        }

        private String getModId() {
            if (this.modId == null) this.modId = this.key.getModId();
            return this.modId;
        }
    }
}
