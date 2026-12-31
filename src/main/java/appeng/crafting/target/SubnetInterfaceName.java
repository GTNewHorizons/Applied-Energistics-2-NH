package appeng.crafting.target;

import static com.gtnewhorizon.gtnhlib.capability.Capabilities.getCapability;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.tileentity.TileEntity;

import org.jspecify.annotations.Nullable;

import appeng.api.crafting.IPatternTargetKeyProvider;
import appeng.api.storage.IMEInventory;
import appeng.crafting.target.SubnetPatternTarget.Display;
import appeng.helpers.DualityInterface;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.StorageBusInventoryHandler;

public final class SubnetInterfaceName {

    private static final SubnetTraversal.Filter NAME_FILTER = new SubnetTraversal.Filter() {

        @Override
        public boolean allowsNetwork(int count) {
            return count <= 128;
        }

        @Override
        public boolean valid(StorageBusInventoryHandler<?> bus) {
            return bus.isValid();
        }

        @Override
        public boolean allowUnresolvedLink() {
            return false;
        }
    };

    private SubnetInterfaceName() {}

    @Nullable
    public static Display resolve(DualityInterface destination) {
        final Set<StorageBusInventoryHandler<?>> items = endpoints(destination.getItemInventory());
        final Set<StorageBusInventoryHandler<?>> fluids = endpoints(destination.getFluidInventory());
        if (items == null || fluids == null) return null;
        final Set<StorageBusInventoryHandler<?>> inputs = new LinkedHashSet<>(items);
        inputs.addAll(fluids);
        if (inputs.isEmpty()) return null;
        final Set<TileEntity> tiles = new LinkedHashSet<>();
        final Map<IPatternTargetKeyProvider, TileEntity> targets = new HashMap<>();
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
                    if (item == fluid || item.getSubnetTargetKey(List.of(item, fluid)) != null) {
                        selected.add(item);
                        selected.add(fluid);
                    }
                }
            }
        }
        if (selected.size() > 1 && selected.iterator().next().getSubnetTargetKey(selected) == null) selected.clear();
        return selected;
    }

    @Nullable
    static Set<StorageBusInventoryHandler<?>> endpoints(@Nullable IMEInventory<?> inventory) {
        if (inventory == null) return Collections.emptySet();
        IMEInventory<?> view = inventory instanceof MEMonitorPassThrough<?>pass ? pass.getInternal() : inventory;
        if (view instanceof NetworkMonitor<?>monitor) view = monitor.getHandler();
        if (!(view instanceof NetworkInventoryHandler<?>network)) return null;
        final List<StorageBusInventoryHandler<?>> buses = SubnetTraversal.findTargets(network, NAME_FILTER);
        return buses == null ? null : new LinkedHashSet<>(buses);
    }
}
