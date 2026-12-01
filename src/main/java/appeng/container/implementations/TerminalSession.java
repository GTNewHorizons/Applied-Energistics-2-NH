package appeng.container.implementations;

import java.io.IOException;
import java.util.Collections;
import java.util.Set;
import java.util.function.Consumer;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.networking.storage.IStackWatcher;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.core.AELog;
import appeng.core.sync.packets.PacketTerminalInventoryUpdate;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

@NullMarked
final class TerminalSession implements IStackWatcherHost {

    private static final long UNKNOWN_AMOUNT = -1;

    private final MEStorage inventory;
    private final @Nullable IStorageGrid storageGrid;
    private final Object2LongOpenHashMap<AEKey> serialByKey = new Object2LongOpenHashMap<>();
    private final Object2LongOpenHashMap<AEKey> changes = new Object2LongOpenHashMap<>();

    private @Nullable IStackWatcher watcher;
    private boolean fullUpdate = true;
    private long nextSerial = 1;
    private Set<AEKey> lastCraftables = Collections.emptySet();
    private Object2LongOpenHashMap<AEKey> previousAmounts = new Object2LongOpenHashMap<>();

    /**
     * @param storageGrid the grid whose whole storage {@code inventory} shows, or null to compare snapshots of
     *                    {@code inventory} on every update
     */
    TerminalSession(MEStorage inventory, @Nullable IStorageGrid storageGrid) {
        this.inventory = inventory;
        this.storageGrid = storageGrid;
        if (storageGrid != null) {
            storageGrid.createStackWatcher(this);
        }
    }

    void close() {
        if (this.watcher != null && this.storageGrid != null) {
            this.storageGrid.destroyStackWatcher(this.watcher);
        }
        this.watcher = null;
    }

    /**
     * @param craftables compared by identity with the previous call
     */
    void emitUpdate(int windowId, Set<AEKey> craftables, Consumer<PacketTerminalInventoryUpdate> sender) {
        if (this.fullUpdate) {
            this.emitFullUpdate(windowId, craftables, sender);
            return;
        }

        if (this.storageGrid == null) {
            final Object2LongOpenHashMap<AEKey> current = this.snapshot();
            this.queueChanges(this.previousAmounts, current);
            this.previousAmounts = current;
        }

        if (craftables != this.lastCraftables) {
            this.queueChanges(craftables, this.lastCraftables);
            this.queueChanges(this.lastCraftables, craftables);
            this.lastCraftables = craftables;
        }

        if (this.changes.isEmpty()) {
            return;
        }

        PacketTerminalInventoryUpdate.Builder builder = null;
        for (Object2LongMap.Entry<AEKey> change : Object2LongMaps.fastIterable(this.changes)) {
            final AEKey key = change.getKey();
            long amount = change.getLongValue();
            if (amount == UNKNOWN_AMOUNT) {
                amount = this.readAmount(key);
            }
            final boolean craftable = craftables.contains(key);
            final long serial = this.serialByKey.getLong(key);
            if (amount <= 0 && !craftable && serial == 0) {
                continue;
            }
            if (builder == null) {
                builder = PacketTerminalInventoryUpdate.builder(windowId, false, sender);
            }
            this.send(builder, key, this.createEntry(key, serial, amount, craftable));
        }
        if (builder != null) {
            builder.finish();
        }
        this.changes.clear();
    }

    private void emitFullUpdate(int windowId, Set<AEKey> craftables, Consumer<PacketTerminalInventoryUpdate> sender) {
        final Object2LongOpenHashMap<AEKey> amounts = this.snapshot();
        if (this.storageGrid == null) {
            this.previousAmounts = amounts;
        }
        this.lastCraftables = craftables;
        this.changes.clear();
        this.fullUpdate = false;

        final PacketTerminalInventoryUpdate.Builder builder = PacketTerminalInventoryUpdate
                .builder(windowId, true, sender);
        for (Object2LongMap.Entry<AEKey> entry : Object2LongMaps.fastIterable(amounts)) {
            final AEKey key = entry.getKey();
            this.send(builder, key, this.createEntry(key, 0, entry.getLongValue(), craftables.contains(key)));
        }
        for (AEKey key : craftables) {
            if (amounts.getLong(key) <= 0) {
                this.send(builder, key, this.createEntry(key, 0, 0, true));
            }
        }
        builder.finish();
    }

    private long readAmount(AEKey key) {
        return this.storageGrid == null ? this.previousAmounts.getLong(key) : this.inventory.getAmount(key);
    }

    private Object2LongOpenHashMap<AEKey> snapshot() {
        final Object2LongOpenHashMap<AEKey> amounts = new Object2LongOpenHashMap<>();
        this.inventory.forEachAmount(amounts::put);
        return amounts;
    }

    private void queueChanges(Object2LongOpenHashMap<AEKey> previous, Object2LongOpenHashMap<AEKey> current) {
        for (AEKey key : previous.keySet()) {
            if (!current.containsKey(key)) {
                this.changes.put(key, 0);
            }
        }
        for (Object2LongMap.Entry<AEKey> entry : Object2LongMaps.fastIterable(current)) {
            if (entry.getLongValue() != previous.getLong(entry.getKey())) {
                this.changes.put(entry.getKey(), entry.getLongValue());
            }
        }
    }

    private void queueChanges(Set<AEKey> from, Set<AEKey> to) {
        for (AEKey key : from) {
            if (!to.contains(key)) {
                this.changes.putIfAbsent(key, UNKNOWN_AMOUNT);
            }
        }
    }

    /**
     * @param serial the serial already assigned to {@code key}, or 0 to assign one
     */
    private TerminalInventoryEntry createEntry(AEKey key, long serial, long amount, boolean craftable) {
        final boolean known = serial != 0;
        if (!known) {
            serial = this.nextSerial++;
            this.serialByKey.put(key, serial);
        }
        final TerminalInventoryEntry entry = new TerminalInventoryEntry(
                serial,
                known ? null : key,
                Math.max(0, amount),
                craftable);
        if (entry.isRemoval()) {
            this.serialByKey.removeLong(key);
        }
        return entry;
    }

    private void send(PacketTerminalInventoryUpdate.Builder builder, AEKey key, TerminalInventoryEntry entry) {
        try {
            builder.add(entry);
        } catch (IOException e) {
            // The client did not learn the serial, so the next change has to send the key again.
            this.serialByKey.removeLong(key);
            AELog.debug(e);
        }
    }

    @Override
    public void updateWatcher(IStackWatcher newWatcher) {
        this.watcher = newWatcher;
        newWatcher.watchAll(true);
    }

    @Override
    public void onStackChange(AEKey what, long amount) {
        this.changes.put(what, amount);
    }
}
