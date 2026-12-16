package appeng.crafting.target;

import static com.gtnewhorizon.gtnhlib.capability.Capabilities.getCapability;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import org.jspecify.annotations.Nullable;

import com.github.bsideup.jabel.Desugar;

import appeng.api.config.AccessRestriction;
import appeng.api.crafting.ICraftingIconProvider;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.crafting.IPatternTargetKeyProvider;
import appeng.api.crafting.PatternMatch;
import appeng.api.interfaces.IInterfaceNameProvider;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEStack;
import appeng.helpers.DualityInterface;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEMonitorPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.StorageBusInventoryHandler;

public final class SubnetPatternTarget implements IPatternTargetKey {

    @Desugar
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

    private final DualityInterface destination;

    public SubnetPatternTarget(DualityInterface destination) {
        this.destination = destination;
    }

    @Override
    public PatternMatch match(ICraftingPatternDetails pattern) {
        return matchWithDisplay(pattern).status();
    }

    PatternTargetQuery.Match matchWithDisplay(ICraftingPatternDetails pattern) {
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
        final PatternMatch status = key.match(pattern);
        if (status == null) return unknown;
        return new PatternTargetQuery.Match(status, status == PatternMatch.MATCH ? describe(inputTiles) : null);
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
    @SuppressWarnings({ "rawtypes", "unchecked" })
    static List<StorageBusInventoryHandler<?>> findStorageBusTargets(NetworkInventoryHandler<?> network,
            IAEStack<?> input) {
        final List<StorageBusInventoryHandler<?>> buses = new ArrayList<>();
        for (IMEInventoryHandler handler : network.getHandlers()) {
            if (!handler.getAccess().hasPermission(AccessRestriction.WRITE)) continue;
            if (handler instanceof StorageBusInventoryHandler<?>bus) {
                if (handler.canAccept(input)) buses.add(bus);
            } else if (!handler.isAutoCraftingInventory() || handler.canAccept(input)) {
                // A fallback inventory may receive the batch when the storage bus fills up.
                return null;
            }
        }
        return buses;
    }
}
