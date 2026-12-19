package appeng.crafting.target;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import com.github.bsideup.jabel.Desugar;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.crafting.PatternMatch;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingMedium;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IInterfaceViewable;
import appeng.core.AELog;
import appeng.crafting.target.SubnetPatternTarget.Display;
import appeng.helpers.DualityInterface;
import appeng.helpers.IInterfaceHost;
import appeng.me.GridAccessException;
import appeng.me.cache.CraftingGridCache;
import appeng.parts.misc.PartPatternRepeater;
import appeng.parts.p2p.PartP2PInterface;
import appeng.util.Platform;

/**
 * Finds the pattern providers whose machine can run a pattern.
 */
public final class PatternTargetQuery {

    @Desugar
    record Match(PatternMatch status, @Nullable Display display) {

        Match(PatternMatch status) {
            this(status, null);
        }
    }

    public static final class Entry {

        public final IInterfaceViewable provider;
        public final PatternMatch match;
        public final @Nullable Display subnetDisplay;
        public final int freeSlots;
        public final int totalSlots;

        private Entry(IInterfaceViewable provider, Match match, int freeSlots, int totalSlots) {
            this.provider = provider;
            this.match = match.status();
            this.subnetDisplay = match.display();
            this.freeSlots = freeSlots;
            this.totalSlots = totalSlots;
        }
    }

    public static final class Result {

        public final List<Entry> entries;
        public final int distinctKeys;
        public final long nanos;

        private Result(List<Entry> entries, int distinctKeys, long nanos) {
            this.entries = entries;
            this.distinctKeys = distinctKeys;
            this.nanos = nanos;
        }
    }

    private PatternTargetQuery() {}

    /**
     * Matches the pattern against every provider reachable from the grid, including grids behind Pattern Repeaters;
     * call it on the server thread.
     */
    public static Result run(IGrid grid, ICraftingPatternDetails pattern) {
        final long start = System.nanoTime();

        final Set<IAEStackType<?>> neededTypes = neededStackTypes(pattern);

        final List<Entry> entries = new ArrayList<>();
        final Map<IPatternTargetKey, Match> results = new HashMap<>();
        final Set<IInterfaceViewable> visited = new HashSet<>();
        final Set<Class<? extends IInterfaceViewable>> supported = AEApi.instance().registries().interfaceTerminal()
                .getSupportedClasses();

        for (IGrid currentGrid : PartPatternRepeater.collectReachableGrids(grid)) {
            for (Class<? extends IInterfaceViewable> c : supported) {
                for (IGridNode node : currentGrid.getMachines(c)) {
                    final IInterfaceViewable machine = (IInterfaceViewable) node.getMachine();
                    // A linked P2P output shows the input's patterns, so the tunnel gets one row: the input's.
                    if (!node.isActive() || isLinkedTunnelOutput(machine)
                            || !visited.add(machine)
                            || !machine.shouldDisplay()) {
                        continue;
                    }

                    final Match match = matchProvider(machine, pattern, results, neededTypes);
                    entries.add(buildEntry(machine, match));
                }
            }
        }

        return new Result(entries, results.size(), System.nanoTime() - start);
    }

    /** Checks the current compatibility of one selected provider. */
    public static PatternMatch matchProvider(IInterfaceViewable provider, ICraftingPatternDetails pattern) {
        if (isLinkedTunnelOutput(provider) || !provider.shouldDisplay()) {
            return PatternMatch.NO_MATCH;
        }
        return matchProvider(provider, pattern, new HashMap<>(), neededStackTypes(pattern)).status();
    }

    private static Set<IAEStackType<?>> neededStackTypes(ICraftingPatternDetails pattern) {
        final Set<IAEStackType<?>> types = new HashSet<>();
        for (IAEStack<?> input : pattern.getCondensedAEInputs()) {
            if (input != null) types.add(input.getStackType());
        }
        return types;
    }

    private static boolean isLinkedTunnelOutput(IInterfaceViewable machine) {
        return machine instanceof PartP2PInterface p2p && p2p.isOutput() && p2p.getInput() != null;
    }

    /**
     * Returns the provider whose row stands for this one: the input of a linked P2P tunnel, else the provider itself.
     */
    private static IInterfaceViewable rowProvider(IInterfaceViewable machine) {
        return isLinkedTunnelOutput(machine) ? ((PartP2PInterface) machine).getInput() : machine;
    }

    /**
     * Returns the providers that push this provider's patterns: every end of a P2P tunnel that faces a block, or the
     * provider alone.
     */
    private static List<IInterfaceViewable> pushingMembers(IInterfaceViewable machine) {
        if (!(machine instanceof PartP2PInterface input)) {
            return Collections.singletonList(machine);
        }

        // Every output reuses the input's crafting list, so a pattern placed in the input runs on all ends.
        final List<IInterfaceViewable> members = new ArrayList<>();
        if (facesBlock(input)) {
            members.add(input);
        }
        try {
            for (PartP2PInterface output : input.getOutputs()) {
                if (facesBlock(output)) {
                    members.add(output);
                }
            }
        } catch (GridAccessException ignored) {
            // The tunnel is offline, so only the input can push.
        }
        return members;
    }

    private static boolean facesBlock(IInterfaceHost host) {
        final TileEntity tile = host.getTileEntity();
        final World world = tile.getWorldObj();
        for (ForgeDirection side : host.getTargets()) {
            if (Platform.getLoadedTileEntity(
                    world,
                    tile.xCoord + side.offsetX,
                    tile.yCoord + side.offsetY,
                    tile.zCoord + side.offsetZ) != null) {
                return true;
            }
        }
        return false;
    }

    private static Match matchProvider(IInterfaceViewable provider, ICraftingPatternDetails pattern,
            Map<IPatternTargetKey, Match> results, Set<IAEStackType<?>> neededTypes) {
        if (!supportsAll(provider.getSupportedStackTypes(), neededTypes)) {
            return new Match(PatternMatch.NO_MATCH);
        }
        final List<IInterfaceViewable> members = pushingMembers(provider);
        if (members.isEmpty()) {
            return new Match(PatternMatch.UNKNOWN);
        }
        if (members.size() == 1) {
            return matchFaces(members.get(0).getPatternTargetKeys(), pattern, results);
        }
        boolean notReady = false;
        boolean unknown = false;
        Match display = null;
        boolean sameDisplay = true;
        for (IInterfaceViewable member : members) {
            final Match memberMatch = matchFaces(member.getPatternTargetKeys(), pattern, results);
            switch (memberMatch.status()) {
                case NO_MATCH:
                    return new Match(PatternMatch.NO_MATCH);
                case NOT_READY:
                    notReady = true;
                    break;
                case UNKNOWN:
                    unknown = true;
                    break;
                case MATCH:
                    if (display == null) {
                        display = memberMatch;
                    } else if (!SubnetPatternTarget.sameDisplay(display.display(), memberMatch.display())) {
                        sameDisplay = false;
                    }
                    break;
                default:
                    break;
            }
        }
        if (notReady) {
            return new Match(PatternMatch.NOT_READY);
        }
        if (unknown) {
            return new Match(PatternMatch.UNKNOWN);
        }
        return new Match(PatternMatch.MATCH, sameDisplay && display != null ? display.display() : null);
    }

    private static Match matchFaces(List<IPatternTargetKey> keys, ICraftingPatternDetails pattern,
            Map<IPatternTargetKey, Match> results) {
        boolean unknown = keys.isEmpty();
        boolean notReady = false;
        // A provider can use any of its faces, but each P2P member must be checked separately.
        for (IPatternTargetKey key : keys) {
            final Match match = cachedMatch(results, key, pattern);
            switch (match.status()) {
                case MATCH:
                    return match;
                case UNKNOWN:
                    unknown = true;
                    break;
                case NOT_READY:
                    notReady = true;
                    break;
                default:
                    break;
            }
        }
        if (unknown) {
            return new Match(PatternMatch.UNKNOWN);
        }
        return new Match(notReady ? PatternMatch.NOT_READY : PatternMatch.NO_MATCH);
    }

    static Match matchKey(IPatternTargetKey key, ICraftingPatternDetails pattern,
            Map<IPatternTargetKey, Match> results) {
        // A broken key from another mod must not take the query down with it.
        try {
            if (key instanceof SubnetPatternTarget subnet) return subnet.matchWithDisplay(pattern, results);
            final PatternMatch match = key.match(pattern);
            return new Match(match == null ? PatternMatch.UNKNOWN : match);
        } catch (RuntimeException e) {
            AELog.error(e, "Pattern target key " + key.getClass().getName() + " failed");
            return new Match(PatternMatch.UNKNOWN);
        }
    }

    static Match cachedMatch(Map<IPatternTargetKey, Match> results, IPatternTargetKey key,
            ICraftingPatternDetails pattern) {
        Match match = results.get(key);
        if (match != null) return match;
        // The subnet path resolves another key while this one is being evaluated, so avoid computeIfAbsent's
        // modification check. The placeholder also breaks a key that resolves to itself.
        results.put(key, new Match(PatternMatch.UNKNOWN));
        match = matchKey(key, pattern, results);
        results.put(key, match);
        return match;
    }

    private static boolean supportsAll(IAEStackType<?>[] supportedTypes, Set<IAEStackType<?>> neededTypes) {
        for (IAEStackType<?> needed : neededTypes) {
            boolean found = false;
            for (IAEStackType<?> type : supportedTypes) {
                if (type == needed) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private static Entry buildEntry(IInterfaceViewable provider, Match match) {
        final IInventory patterns = provider.getPatterns();
        if (patterns == null) {
            return new Entry(provider, match, 0, 0);
        }

        final int slots = Math.min(provider.numSlots(), patterns.getSizeInventory());
        int free = 0;
        for (int i = 0; i < slots; i++) {
            if (patterns.getStackInSlot(i) == null) {
                free++;
            }
        }
        return new Entry(provider, match, free, slots);
    }

    /**
     * Puts one pattern into the first free slot of a provider reachable from the grid; returns false if the provider is
     * gone, full or the player lacks BUILD on its grid.
     */
    public static boolean insertPattern(IInterfaceViewable provider, IGrid grid, EntityPlayer player,
            ItemStack pattern) {
        final IInventory patterns = provider.getPatterns();
        if (!canModify(provider, grid, player) || patterns == null) {
            return false;
        }
        final int slots = Math.min(provider.numSlots(), patterns.getSizeInventory());
        for (int i = 0; i < slots; i++) {
            if (patterns.getStackInSlot(i) == null && patterns.isItemValidForSlot(i, pattern)) {
                final ItemStack single = pattern.copy();
                single.stackSize = 1;
                patterns.setInventorySlotContents(i, single);
                return true;
            }
        }
        return false;
    }

    /**
     * Lists the patterns on the grid and on grids behind Pattern Repeaters that make the same primary output.
     */
    public static List<Conflict> findConflicts(IGrid grid, ICraftingPatternDetails pattern) {
        final IAEStack<?> output = primaryOutput(pattern);
        if (output == null) {
            return Collections.emptyList();
        }

        final Map<IInterfaceViewable, Set<ICraftingPatternDetails>> candidates = new LinkedHashMap<>();
        for (IGrid currentGrid : PartPatternRepeater.collectReachableGrids(grid)) {
            if (!(currentGrid.getCache(ICraftingGrid.class) instanceof CraftingGridCache craftingGrid)) {
                continue;
            }
            final List<ICraftingPatternDetails> existing = craftingGrid.getCraftingMultiPatterns().get(output);
            if (existing == null) {
                continue;
            }
            for (ICraftingPatternDetails details : existing) {
                // A Pattern Repeater re-offers patterns of another grid; that grid is walked too, so skipping the
                // repeater here keeps each pattern once.
                for (ICraftingMedium medium : craftingGrid.getMediums(details)) {
                    final Object host = medium instanceof DualityInterface duality ? duality.getHost() : medium;
                    final IInterfaceViewable provider = host instanceof IInterfaceViewable viewable
                            ? rowProvider(viewable)
                            : null;
                    if (provider != null) {
                        candidates.computeIfAbsent(provider, p -> new HashSet<>()).add(details);
                    }
                }
            }
        }
        final List<Conflict> conflicts = new ArrayList<>();
        candidates.forEach((provider, details) -> addConflicts(conflicts, provider, details, pattern));
        return conflicts;
    }

    /**
     * Takes the conflicting pattern out of its provider; returns null if it moved, or the player lacks BUILD.
     */
    public static ItemStack extractPattern(Conflict conflict, IGrid grid, EntityPlayer player) {
        final IInventory patterns = conflict.provider.getPatterns();
        if (!canModify(conflict.provider, grid, player) || patterns == null
                || conflict.slot >= patterns.getSizeInventory()
                || !ItemStack.areItemStacksEqual(patterns.getStackInSlot(conflict.slot), conflict.pattern)) {
            return null;
        }
        final ItemStack removed = patterns.getStackInSlot(conflict.slot);
        patterns.setInventorySlotContents(conflict.slot, null);
        return removed;
    }

    private static void addConflicts(List<Conflict> conflicts, IInterfaceViewable provider,
            Set<ICraftingPatternDetails> candidates, ICraftingPatternDetails pattern) {
        final IInventory patterns = provider.getPatterns();
        final TileEntity tile = provider.getTileEntity();
        if (patterns == null || tile == null || tile.getWorldObj() == null) {
            return;
        }
        final int slots = Math.min(provider.numSlots(), patterns.getSizeInventory());
        for (int i = 0; i < slots; i++) {
            final ItemStack stack = patterns.getStackInSlot(i);
            if (stack != null && stack.getItem() instanceof ICraftingPatternItem item) {
                final ICraftingPatternDetails details = item.getPatternForItem(stack, tile.getWorldObj());
                if (details != null && candidates.contains(details)) {
                    conflicts.add(new Conflict(provider, i, stack.copy(), sameRecipe(details, pattern)));
                }
            }
        }
    }

    public static IAEStack<?> primaryOutput(ICraftingPatternDetails pattern) {
        for (IAEStack<?> output : pattern.getCondensedAEOutputs()) {
            if (output != null) {
                return output;
            }
        }
        return null;
    }

    private static boolean sameRecipe(ICraftingPatternDetails a, ICraftingPatternDetails b) {
        return a.isCraftable() == b.isCraftable() && sameStacks(a.getCondensedAEInputs(), b.getCondensedAEInputs())
                && sameStacks(a.getCondensedAEOutputs(), b.getCondensedAEOutputs());
    }

    // Condensed arrays have no fixed order, so each stack is matched against any unused one of the other side.
    private static boolean sameStacks(IAEStack<?>[] a, IAEStack<?>[] b) {
        if (a.length != b.length) {
            return false;
        }
        final boolean[] used = new boolean[b.length];
        for (IAEStack<?> stack : a) {
            boolean found = false;
            for (int i = 0; i < b.length; i++) {
                if (!used[i] && stack != null && stack.equals(b[i]) && stack.getStackSize() == b[i].getStackSize()) {
                    used[i] = true;
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the free upgrade slot of an ME interface that takes this Pattern Capacity Card, or -1.
     */
    public static int findCapacityCardSlot(IInterfaceViewable provider, ItemStack card) {
        if (!(provider instanceof IInterfaceHost host)) {
            return -1;
        }
        final IInventory upgrades = host.getInterfaceDuality().getUpgrades();
        for (int i = 0; i < upgrades.getSizeInventory(); i++) {
            if (upgrades.getStackInSlot(i) == null && upgrades.isItemValidForSlot(i, card)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Puts one Pattern Capacity Card into the given upgrade slot found by {@link #findCapacityCardSlot}.
     */
    public static void installCapacityCard(IInterfaceViewable provider, int slot, ItemStack card) {
        final ItemStack single = card.copy();
        single.stackSize = 1;
        ((IInterfaceHost) provider).getInterfaceDuality().getUpgrades().setInventorySlotContents(slot, single);
    }

    /**
     * Returns whether the provider is still in place, reachable from the grid and open to the player's BUILD.
     */
    public static boolean canModify(IInterfaceViewable provider, IGrid grid, EntityPlayer player) {
        // The provider was picked when the list was built, so it may have been broken or unlinked since.
        final TileEntity tile = provider.getTileEntity();
        if (tile == null || tile.isInvalid()
                || tile.getWorldObj().getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) != tile) {
            return false;
        }
        final IGridNode node = provider.getGridNode(ForgeDirection.UNKNOWN);
        if (node == null || !node.isActive()
                || !PartPatternRepeater.collectReachableGrids(grid).contains(node.getGrid())) {
            return false;
        }
        final ISecurityGrid security = node.getGrid().getCache(ISecurityGrid.class);
        return security.hasPermission(player, SecurityPermissions.BUILD);
    }

    public static final class Conflict {

        public final IInterfaceViewable provider;
        public final int slot;
        public final ItemStack pattern;
        public final boolean sameRecipe;

        private Conflict(IInterfaceViewable provider, int slot, ItemStack pattern, boolean sameRecipe) {
            this.provider = provider;
            this.slot = slot;
            this.pattern = pattern;
            this.sameRecipe = sameRecipe;
        }
    }
}
