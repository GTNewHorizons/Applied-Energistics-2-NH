package appeng.crafting.target;

import static com.gtnewhorizon.gtnhlib.capability.Capabilities.getCapability;

import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.tileentity.TileEntity;

import appeng.api.config.AccessRestriction;
import appeng.api.crafting.IPatternTargetKeyProvider;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.helpers.DualityInterface;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.StorageBusInventoryHandler;

public final class SubnetInterfaceName {

    private SubnetInterfaceName() {}

    public static SubnetPatternTarget.Display resolve(DualityInterface destination) {
        final Set<StorageBusInventoryHandler<?>> items = endpoints(destination.getItemInventory());
        final Set<StorageBusInventoryHandler<?>> fluids = endpoints(destination.getFluidInventory());
        if (items == null || fluids == null) return null;
        final Set<StorageBusInventoryHandler<?>> inputs = new LinkedHashSet<>(items);
        inputs.addAll(fluids);
        if (inputs.isEmpty()) return null;
        final Set<TileEntity> tiles = new LinkedHashSet<>();
        final Map<IPatternTargetKeyProvider, TileEntity> targets = new java.util.LinkedHashMap<>();
        final Set<IPatternTargetKeyProvider> itemInputs = new LinkedHashSet<>();
        final Set<IPatternTargetKeyProvider> fluidInputs = new LinkedHashSet<>();
        for (StorageBusInventoryHandler<?> bus : inputs) {
            final TileEntity tile = bus.getTarget().tile();
            tiles.add(tile);
            final IPatternTargetKeyProvider provider = getCapability(
                    tile,
                    IPatternTargetKeyProvider.class,
                    bus.getTargetSide());
            if (provider == null && inputs.size() > 1) return null;
            targets.put(provider, tile);
            if (items.contains(bus)) itemInputs.add(provider);
            if (fluids.contains(bus)) fluidInputs.add(provider);
        }
        if (tiles.size() == 1) return SubnetPatternTarget.describe(tiles);
        final Set<IPatternTargetKeyProvider> selected = commonInputs(itemInputs, fluidInputs);
        if (selected.isEmpty()) return null;
        tiles.clear();
        for (IPatternTargetKeyProvider input : selected) tiles.add(targets.get(input));
        return SubnetPatternTarget.describe(tiles);
    }

    static Set<IPatternTargetKeyProvider> commonInputs(Set<IPatternTargetKeyProvider> items,
            Set<IPatternTargetKeyProvider> fluids) {
        final Set<IPatternTargetKeyProvider> selected = new LinkedHashSet<>();
        if (items.isEmpty() || fluids.isEmpty()) {
            selected.addAll(items);
            selected.addAll(fluids);
        } else {
            for (IPatternTargetKeyProvider item : items) {
                for (IPatternTargetKeyProvider fluid : fluids) {
                    if (item == fluid || item.getSubnetTargetKey(java.util.Arrays.asList(item, fluid)) != null) {
                        selected.add(item);
                        selected.add(fluid);
                    }
                }
            }
        }
        if (selected.size() > 1 && selected.iterator().next().getSubnetTargetKey(selected) == null) selected.clear();
        return selected;
    }

    static Set<StorageBusInventoryHandler<?>> endpoints(IMEInventory<?> inventory) {
        final Set<StorageBusInventoryHandler<?>> buses = new LinkedHashSet<>();
        if (inventory == null) return buses;
        final NetworkInventoryHandler<?> network = networkOf(inventory);
        return network != null && collect(network, buses, new IdentityHashMap<>()) ? buses : null;
    }

    private static NetworkInventoryHandler<?> networkOf(IMEInventory<?> inventory) {
        final IMEInventory<?> view = inventory instanceof MEMonitorPassThrough<?>pass ? pass.getInternal() : inventory;
        if (view instanceof NetworkInventoryHandler<?>network) return network;
        return view instanceof NetworkMonitor<?>monitor
                && monitor.getHandler() instanceof NetworkInventoryHandler<?>network ? network : null;
    }

    private static boolean collect(NetworkInventoryHandler<?> network, Set<StorageBusInventoryHandler<?>> buses,
            Map<NetworkInventoryHandler<?>, Boolean> completed) {
        final Boolean done = completed.putIfAbsent(network, false);
        if (done != null) return done;
        if (completed.size() > 128) return false;
        for (IMEInventoryHandler<?> handler : network.getHandlers()) {
            if (!handler.getAccess().hasPermission(AccessRestriction.WRITE) || handler.isAutoCraftingInventory())
                continue;
            if (!(handler instanceof StorageBusInventoryHandler<?>bus) || !bus.isValid()) return false;
            final NetworkInventoryHandler<?> nested = networkOf(bus.getInventory());
            if (nested == null) {
                if (bus.getInventory() instanceof MEMonitorPassThrough<?>) return false;
                buses.add(bus);
            } else if (!collect(nested, buses, completed)) return false;
        }
        completed.put(network, true);
        return true;
    }
}
