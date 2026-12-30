package appeng.crafting.target;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import org.junit.Test;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.crafting.PatternMatch;
import appeng.api.interfaces.IInterfaceNameProvider;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.NullInventory;
import appeng.me.storage.StorageBusInventoryHandler;

public class SubnetPatternTargetTest {

    private static StorageBusInventoryHandler<IAEFluidStack> fluidLink(NetworkInventoryHandler<IAEFluidStack> next) {
        return new StorageBusInventoryHandler<>(next, null, () -> AccessRestriction.READ_WRITE, null, null) {

            @Override
            public boolean isValid() {
                return true;
            }
        };
    }

    @Test
    public void followsSharedFluidSubnetOnce() {
        final NetworkInventoryHandler<IAEFluidStack> root = new NetworkInventoryHandler<>(null, null);
        final NetworkInventoryHandler<IAEFluidStack> shared = new NetworkInventoryHandler<>(null, null);
        root.addNewStorage(fluidLink(shared));
        root.addNewStorage(fluidLink(shared));
        final StorageBusInventoryHandler<IAEFluidStack> hatch = new StorageBusInventoryHandler<>(
                new NullInventory<IAEFluidStack>() {

                    @Override
                    public AccessRestriction getAccess() {
                        return AccessRestriction.READ_WRITE;
                    }

                    @Override
                    public boolean canAccept(IAEFluidStack input) {
                        return true;
                    }
                },
                null,
                () -> AccessRestriction.READ_WRITE,
                null,
                null) {

            @Override
            public boolean isValid() {
                return true;
            }
        };
        shared.addNewStorage(hatch);
        assertEquals(Collections.singleton(hatch), SubnetInterfaceName.endpoints(root));
        assertEquals(Collections.singletonList(hatch), SubnetPatternTarget.findStorageBusTargets(root, null));
    }

    @Test
    public void limitsNetworkCountOnlyForInterfaceNames() {
        final NetworkInventoryHandler<IAEFluidStack> root = new NetworkInventoryHandler<>(null, null);
        for (int i = 1; i < 128; i++) {
            root.addNewStorage(fluidLink(new NetworkInventoryHandler<>(null, null)));
        }
        assertEquals(Collections.emptySet(), SubnetInterfaceName.endpoints(root));
        root.addNewStorage(fluidLink(new NetworkInventoryHandler<>(null, null)));
        assertNull(SubnetInterfaceName.endpoints(root));
        assertEquals(Collections.emptyList(), SubnetPatternTarget.findStorageBusTargets(root, null));
    }

    @Test
    public void rejectsFluidSubnetCycle() {
        final NetworkInventoryHandler<IAEFluidStack> root = new NetworkInventoryHandler<>(null, null);
        final NetworkInventoryHandler<IAEFluidStack> nested = new NetworkInventoryHandler<>(null, null);
        root.addNewStorage(fluidLink(nested));
        nested.addNewStorage(fluidLink(root));
        assertNull(SubnetInterfaceName.endpoints(root));
        assertNull(SubnetPatternTarget.findStorageBusTargets(root, null));
    }

    private final NetworkInventoryHandler<IAEItemStack> network = new NetworkInventoryHandler<>(null, null);
    private final StorageBusInventoryHandler<IAEItemStack> bus = new StorageBusInventoryHandler<>(
            new WritableInventory(),
            null,
            () -> AccessRestriction.READ_WRITE,
            null,
            null) {

        @Override
        public boolean isValid() {
            return true;
        }
    };

    @Test
    public void findsWritableStorageBus() {
        final IAEItemStack input = null;
        network.addNewStorage(bus);
        network.addNewStorage(new NullInventory<>());

        assertEquals(Collections.singletonList(bus), SubnetPatternTarget.findStorageBusTargets(network, input));
    }

    @Test
    public void rejectsFallbackStorageEvenAtLowerPriority() {
        final IAEItemStack input = null;
        bus.setPriority(100);
        network.addNewStorage(bus);
        network.addNewStorage(new WritableInventory());

        assertNull(SubnetInterfaceName.endpoints(network));
        assertNull(SubnetPatternTarget.findStorageBusTargets(network, input));
    }

    @Test
    public void rejectsStorageBusThatRejectsTheInput() {
        final IAEItemStack input = null;
        final StorageBusInventoryHandler<IAEItemStack> filtered = new StorageBusInventoryHandler<>(
                new NullInventory<IAEItemStack>() {

                    @Override
                    public AccessRestriction getAccess() {
                        return AccessRestriction.READ_WRITE;
                    }

                    @Override
                    public boolean canAccept(IAEItemStack input) {
                        return false;
                    }
                },
                null,
                () -> AccessRestriction.READ_WRITE,
                null,
                null) {

            @Override
            public boolean isValid() {
                return true;
            }
        };
        network.addNewStorage(filtered);

        assertEquals(Collections.singleton(filtered), SubnetInterfaceName.endpoints(network));
        assertEquals(Collections.emptyList(), SubnetPatternTarget.findStorageBusTargets(network, input));
    }

    @Test
    public void showsItemBusConfigurationEvenWhenFluidHatchHasNone() {
        final ItemStack furnace = new ItemStack(new Item());
        final ItemStack circuit = new ItemStack(new Item());
        final IInterfaceNameProvider itemBus = new IInterfaceNameProvider() {

            @Override
            public IChatComponent getInterfaceNameSuffix() {
                return new ChatComponentText(" [1]");
            }

            @Override
            public List<ItemStack> getMachineConfigIcons() {
                return Collections.singletonList(circuit);
            }
        };

        final SubnetPatternTarget.Display display = SubnetPatternTarget
                .describe(furnace, Arrays.asList(() -> null, itemBus, itemBus));

        assertEquals(furnace, display.icon());
        assertEquals(" [1]", display.suffix().getUnformattedText());
        assertEquals(Collections.singletonList(circuit), display.configIcons());
    }

    @Test
    public void cachesNestedMatchesWithoutReentrantMapUpdate() {
        final Map<IPatternTargetKey, PatternTargetQuery.Match> results = new HashMap<>();
        final int[] innerCalls = { 0 };
        final IPatternTargetKey inner = pattern -> {
            innerCalls[0]++;
            return PatternMatch.MATCH;
        };
        final IPatternTargetKey outer = pattern -> PatternTargetQuery.cachedMatch(results, inner, pattern).status()
                == PatternMatch.MATCH ? PatternMatch.MATCH : PatternMatch.NO_MATCH;

        final PatternTargetQuery.Match first = PatternTargetQuery.cachedMatch(results, outer, null);
        final PatternTargetQuery.Match second = PatternTargetQuery.cachedMatch(results, outer, null);

        assertEquals(PatternMatch.MATCH, first.status());
        assertEquals(PatternMatch.MATCH, second.status());
        assertEquals(1, innerCalls[0]);
    }

    private static class WritableInventory extends NullInventory<IAEItemStack> {

        @Override
        public AccessRestriction getAccess() {
            return AccessRestriction.READ_WRITE;
        }

        @Override
        public boolean canAccept(IAEItemStack input) {
            return true;
        }

        @Override
        public IAEItemStack injectItems(IAEItemStack input, Actionable mode, BaseActionSource src) {
            return null;
        }
    }

    private static class RejectingInventory extends WritableInventory {

        @Override
        public IAEItemStack injectItems(IAEItemStack input, Actionable mode, BaseActionSource src) {
            return input;
        }
    }
}
