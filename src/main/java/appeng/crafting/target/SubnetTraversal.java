package appeng.crafting.target;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import appeng.api.config.AccessRestriction;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.StorageBusInventoryHandler;

final class SubnetTraversal {

    interface Filter {

        boolean follow(StorageBusInventoryHandler<?> bus);

        boolean intercepted(NetworkMonitor<?> monitor);

        boolean accepts(StorageBusInventoryHandler<?> bus);

        boolean acceptsCraftingInput(IMEInventoryHandler<?> handler);
    }

    private SubnetTraversal() {}

    @Nullable
    static List<StorageBusInventoryHandler<?>> findTargets(NetworkInventoryHandler<?> network) {
        return findTargets(network, null);
    }

    @Nullable
    static List<StorageBusInventoryHandler<?>> findTargets(NetworkInventoryHandler<?> network,
            @Nullable Filter filter) {
        final List<StorageBusInventoryHandler<?>> buses = new ArrayList<>();
        return collectTargets(network, filter, buses, new IdentityHashMap<>()) ? buses : null;
    }

    private static boolean collectTargets(NetworkInventoryHandler<?> network, @Nullable Filter filter,
            List<StorageBusInventoryHandler<?>> buses, Map<NetworkInventoryHandler<?>, Boolean> completed) {
        // A second path may reuse a finished network. A path back to an unfinished one forms a cycle.
        final Boolean done = completed.putIfAbsent(network, false);
        if (done != null) return done;
        if (filter == null && completed.size() > 128) return false;
        for (IMEInventoryHandler<?> handler : network.getHandlers()) {
            if (!handler.getAccess().hasPermission(AccessRestriction.WRITE)) continue;
            if (handler instanceof StorageBusInventoryHandler<?>bus) {
                if (filter == null && !bus.isValid()) return false;
                if (filter != null && !filter.follow(bus)) continue;
                final IMEInventory<?> inventory = bus.getInventory();
                IMEInventory<?> view = inventory instanceof MEMonitorPassThrough<?>passThrough
                        ? passThrough.getInternal()
                        : inventory;
                if (view instanceof NetworkMonitor<?>monitor) {
                    if (filter != null && filter.intercepted(monitor)) return false;
                    view = monitor.getHandler();
                    if (!(view instanceof NetworkInventoryHandler<?>)) return false;
                }
                if (view instanceof NetworkInventoryHandler<?>nested) {
                    if (!collectTargets(nested, filter, buses, completed)) return false;
                } else if (filter == null || filter.accepts(bus)) {
                    if (filter == null && inventory instanceof MEMonitorPassThrough<?>) return false;
                    buses.add(bus);
                }
            } else if (!handler.isAutoCraftingInventory() || (filter != null && filter.acceptsCraftingInput(handler))) {
                // A fallback inventory may receive the batch when the storage bus fills up.
                return false;
            }
        }
        completed.put(network, true);
        return true;
    }
}
