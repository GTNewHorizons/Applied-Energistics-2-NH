package appeng.crafting.target;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;

import org.junit.Test;

import appeng.api.config.AccessRestriction;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.crafting.IPatternTargetKeyProvider;
import appeng.api.crafting.PatternMatch;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.data.IAEFluidStack;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.me.storage.NullInventory;
import appeng.me.storage.StorageBusInventoryHandler;

public class SubnetInterfaceNameTest {

    private static final class Input implements IPatternTargetKeyProvider {

        private final Object controller;

        Input(Object controller) {
            this.controller = controller;
        }

        @Override
        public IPatternTargetKey getTargetKey() {
            return pattern -> PatternMatch.UNKNOWN;
        }

        @Override
        public IPatternTargetKey getSubnetTargetKey(Collection<IPatternTargetKeyProvider> inputs) {
            for (IPatternTargetKeyProvider input : inputs) {
                if (((Input) input).controller != controller) return null;
            }
            return getTargetKey();
        }
    }

    @Test
    public void requiresOneControllerForItemBusAndFluidHatch() {
        final Object assembler = new Object();
        final Input itemBus = new Input(assembler);
        final Input fluidHatch = new Input(assembler);
        final Object other = new Object();
        final Input otherHatch = new Input(other);
        assertEquals(
                Set.of(itemBus, fluidHatch),
                SubnetInterfaceName.commonInputs(Set.of(itemBus), Set.of(fluidHatch)));
        assertEquals(
                Set.of(itemBus, fluidHatch),
                SubnetInterfaceName.commonInputs(Set.of(itemBus), Set.of(fluidHatch, otherHatch)));
        assertTrue(SubnetInterfaceName.commonInputs(Set.of(itemBus), Set.of(otherHatch)).isEmpty());
        assertTrue(
                SubnetInterfaceName.commonInputs(Set.of(itemBus, new Input(other)), Set.of(fluidHatch, otherHatch))
                        .isEmpty());
    }

    private final NetworkInventoryHandler<IAEFluidStack> root = new NetworkInventoryHandler<>(null, null);
    private final NetworkInventoryHandler<IAEFluidStack> shared = new NetworkInventoryHandler<>(null, null);

    private static StorageBusInventoryHandler<IAEFluidStack> bus(IMEInventory<IAEFluidStack> inventory) {
        return new StorageBusInventoryHandler<>(inventory, null, () -> AccessRestriction.READ_WRITE, null, null) {

            @Override
            public boolean isValid() {
                return true;
            }
        };
    }

    @Test
    public void findsHatchDirectlyAndThroughSharedSubnet() {
        final StorageBusInventoryHandler<IAEFluidStack> hatch = bus(new NullInventory<IAEFluidStack>() {

            @Override
            public AccessRestriction getAccess() {
                return AccessRestriction.READ_WRITE;
            }
        });
        shared.addNewStorage(hatch);
        assertEquals(Collections.singleton(hatch), SubnetInterfaceName.endpoints(shared));
        root.addNewStorage(bus(shared));
        root.addNewStorage(bus(shared));
        assertEquals(Collections.singleton(hatch), SubnetInterfaceName.endpoints(root));
    }

    @Test
    public void rejectsInvalidLinkToSharedSubnet() {
        root.addNewStorage(
                new StorageBusInventoryHandler<>(shared, null, () -> AccessRestriction.READ_WRITE, null, null) {

                    @Override
                    public boolean isValid() {
                        return false;
                    }
                });
        assertNull(SubnetInterfaceName.endpoints(root));
    }

    @Test
    public void rejectsCycle() {
        root.addNewStorage(bus(shared));
        shared.addNewStorage(bus(root));
        assertNull(SubnetInterfaceName.endpoints(root));
    }
}
