package appeng.crafting.target;

import static com.gtnewhorizon.gtnhlib.capability.Capabilities.getCapability;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import org.jspecify.annotations.Nullable;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.crafting.ICraftingIconProvider;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.crafting.IPatternTargetKeyProvider;
import appeng.api.crafting.PatternMatch;
import appeng.api.interfaces.IInterfaceNameProvider;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.helpers.DualityInterface;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEMonitorIFluidHandler;
import appeng.me.storage.MEMonitorIInventory;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.StorageBusInventoryHandler;

public final class SubnetPatternTarget implements IPatternTargetKey {

    public record Display(ItemStack icon, @Nullable IChatComponent suffix, List<ItemStack> configIcons) {}

    static Display describe(ItemStack icon, List<IInterfaceNameProvider> providers) {
        final List<IChatComponent> suffixes = new ArrayList<>();
        final List<ItemStack> configIcons = new ArrayList<>();
        for (IInterfaceNameProvider provider : providers) {
            final IChatComponent suffix = provider.getInterfaceNameSuffix();
            if (suffix != null && !suffixes.contains(suffix)) suffixes.add(suffix);
            for (ItemStack config : provider.getMachineConfigIcons()) {
                if (configIcons.stream().noneMatch(existing -> ItemStack.areItemStacksEqual(existing, config))) {
                    configIcons.add(config);
                }
            }
        }
        final IChatComponent suffix = suffixes.isEmpty() ? null : new ChatComponentText("");
        if (suffix != null) {
            for (IChatComponent part : suffixes) suffix.appendSibling(part.createCopy());
        }
        return new Display(icon, suffix, configIcons);
    }

    static boolean sameDisplay(@Nullable Display first, @Nullable Display second) {
        if (first == second) return true;
        if (first == null || second == null) return false;
        if (!ItemStack.areItemStacksEqual(first.icon(), second.icon())) return false;
        final IChatComponent firstSuffix = first.suffix();
        final IChatComponent secondSuffix = second.suffix();
        if (firstSuffix == null ? secondSuffix != null
                : secondSuffix == null || !firstSuffix.getUnformattedText().equals(secondSuffix.getUnformattedText())) {
            return false;
        }
        if (first.configIcons().size() != second.configIcons().size()) return false;
        for (int i = 0; i < first.configIcons().size(); i++) {
            if (!ItemStack.areItemStacksEqual(first.configIcons().get(i), second.configIcons().get(i))) return false;
        }
        return true;
    }

    private final DualityInterface destination;

    public SubnetPatternTarget(DualityInterface destination) {
        this.destination = destination;
    }

    @Override
    public PatternMatch match(ICraftingPatternDetails pattern) {
        return matchWithDisplay(pattern, new HashMap<>()).status();
    }

    PatternTargetQuery.Match matchWithDisplay(ICraftingPatternDetails pattern,
            Map<IPatternTargetKey, PatternTargetQuery.Match> results) {
        final PatternTargetQuery.Match unknown = new PatternTargetQuery.Match(PatternMatch.UNKNOWN);
        if (pattern.isCraftable() || pattern.canSubstitute()) return unknown;
        final Set<IPatternTargetKeyProvider> targets = new LinkedHashSet<>();
        final Set<TileEntity> inputTiles = new LinkedHashSet<>();
        for (IAEStack<?> input : pattern.getCondensedAEInputs()) {
            if (!(this.destination.getMEMonitor(input.getStackType()) instanceof MEMonitorPassThrough<?>passThrough)
                    || !(passThrough.getInternal() instanceof NetworkMonitor<?>monitor)
                    || !(monitor.getHandler() instanceof NetworkInventoryHandler<?>network)) {
                return unknown;
            }
            if (monitor.isIntercepted(input)) return unknown;
            final List<StorageBusInventoryHandler<?>> buses = findStorageBusTargets(network, input);
            if (buses == null || buses.isEmpty()) return unknown;
            for (StorageBusInventoryHandler<?> bus : buses) {
                final TileEntity tile = bus.getTarget().tile();
                final IPatternTargetKeyProvider target = getCapability(
                        tile,
                        IPatternTargetKeyProvider.class,
                        bus.getTargetSide());
                if (target == null) return unknown;
                targets.add(target);
                inputTiles.add(tile);
            }
        }
        if (targets.isEmpty()) return unknown;
        final IPatternTargetKey key = targets.iterator().next().getSubnetTargetKey(targets);
        if (key == null) return unknown;
        final PatternTargetQuery.Match match = PatternTargetQuery.cachedMatch(results, key, pattern);
        if (match.status() != PatternMatch.MATCH) return match;
        return new PatternTargetQuery.Match(PatternMatch.MATCH, describe(inputTiles));
    }

    @Nullable
    private static Display describe(Set<TileEntity> inputTiles) {
        ItemStack icon = null;
        final List<IInterfaceNameProvider> providers = new ArrayList<>();
        for (TileEntity tile : inputTiles) {
            if (icon == null) {
                final ICraftingIconProvider provider = getCapability(tile, ICraftingIconProvider.class);
                if (provider != null) icon = provider.getMachineCraftingIcon();
            }
            if (tile instanceof IInterfaceNameProvider provider) providers.add(provider);
        }
        return icon == null ? null : describe(icon, providers);
    }

    @Nullable
    static List<StorageBusInventoryHandler<?>> findStorageBusTargets(NetworkInventoryHandler<?> network,
            IAEStack<?> input) {
        final List<StorageBusInventoryHandler<?>> buses = new ArrayList<>();
        return collectTargets(network, input, buses, new IdentityHashMap<>()) ? buses : null;
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static boolean collectTargets(NetworkInventoryHandler<?> network, IAEStack<?> input,
            List<StorageBusInventoryHandler<?>> buses, Map<NetworkInventoryHandler<?>, Boolean> completed) {
        // A second path may reuse a finished network. A path back to an unfinished one forms a cycle.
        final Boolean done = completed.putIfAbsent(network, false);
        if (done != null) return done;
        for (IMEInventoryHandler handler : network.getHandlers()) {
            if (!handler.getAccess().hasPermission(AccessRestriction.WRITE)) continue;
            if (handler instanceof StorageBusInventoryHandler<?>bus) {
                if (!handler.canAccept(input)) continue;
                final IMEInventory<?> inventory = bus.getInventory();
                IMEInventory<?> view = inventory instanceof MEMonitorPassThrough<?>passThrough
                        ? passThrough.getInternal()
                        : inventory;
                if (view instanceof NetworkMonitor<?>monitor) {
                    if (monitor.isIntercepted(input)) return false;
                    view = monitor.getHandler();
                    if (!(view instanceof NetworkInventoryHandler<?>)) return false;
                }
                if (view instanceof NetworkInventoryHandler<?>nested) {
                    if (!collectTargets(nested, input, buses, completed)) return false;
                } else if (canInsert(bus, input)) {
                    buses.add(bus);
                }
            } else if (!handler.isAutoCraftingInventory() || canInsert(handler, input)) {
                // A fallback inventory may receive the batch when the storage bus fills up.
                return false;
            }
        }
        completed.put(network, true);
        return true;
    }

    private static boolean canInsert(StorageBusInventoryHandler<?> bus, IAEStack<?> input) {
        if (input == null) return true;
        final IMEInventory<?> inventory = bus.getInventory();
        if (inventory instanceof MEMonitorIInventory items && input instanceof IAEItemStack item) {
            return items.canAcceptStructurally(item);
        }
        if (inventory instanceof MEMonitorIFluidHandler fluids && input instanceof IAEFluidStack fluid) {
            return fluids.canAcceptStructurally(fluid);
        }
        return canInsert((IMEInventoryHandler) bus, input);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static boolean canInsert(IMEInventoryHandler handler, IAEStack input) {
        if (!handler.canAccept(input)) return false;
        if (input == null) return true;
        // MEMonitorIInventory and MEMonitorIFluidHandler accept any input, so simulate the insert to check the target.
        final IAEStack remainder = handler.injectItems(input.copy(), Actionable.SIMULATE, null);
        return remainder == null || remainder.getStackSize() < input.getStackSize();
    }
}
