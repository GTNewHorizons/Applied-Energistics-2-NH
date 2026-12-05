package appeng.test.me.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import appeng.api.config.Actionable;
import appeng.api.config.StorageFilter;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.me.storage.MEMonitorIInventory;
import appeng.util.InventoryAdaptor;
import appeng.util.inv.AdaptorIInventory;
import appeng.util.inv.AdaptorList;
import appeng.util.inv.ItemSlot;
import appeng.util.item.AEItemStack;

public class MEMonitorIInventoryFunctionalTest {

    @Test
    public void boundsRetainedTypesWithoutReadingTheCache() {
        final int slots = 54;
        final Item item = new Item().setHasSubtypes(true);
        final List<ItemStack> contents = new ArrayList<>();
        for (int slot = 0; slot < slots; slot++) {
            contents.add(null);
        }
        final MEMonitorIInventory monitor = new MEMonitorIInventory(new AdaptorList(contents));
        monitor.setMode(StorageFilter.NONE);

        for (int poll = 0; poll < 512; poll++) {
            for (int slot = 0; slot < slots; slot++) {
                contents.set(slot, new ItemStack(item, 1, poll * slots + slot));
            }
            monitor.onTick();
            // size() does not iterate or clean the list; iteration would hide the regression.
            assertTrue(monitor.getStorageList().size() <= 2 * slots);
        }

        long total = 0;
        for (final IAEItemStack stack : monitor.getStorageList()) {
            total += stack.getStackSize();
        }
        assertEquals(slots, total);

        contents.clear();
        monitor.onTick();
        assertTrue(monitor.getStorageList().isEmpty());
    }

    private static final Item ITEM_A = new Item();
    private static final Item ITEM_B = new Item();

    @Test
    public void rejectedInsertRescansOncePerTick() {
        final IInventory inv = new InventoryBasic("test", false, 1);
        inv.setInventorySlotContents(0, new ItemStack(ITEM_A, 64));
        final CountingAdaptor adaptor = new CountingAdaptor(inv);
        final TickedMonitor monitor = new TickedMonitor(adaptor);
        monitor.tick = 1;
        monitor.onTick();
        final int scans = adaptor.scans;

        final IAEItemStack left = monitor
                .injectItems(AEItemStack.create(new ItemStack(ITEM_B, 10)), Actionable.MODULATE, null);
        assertEquals(10, left.getStackSize());
        assertEquals(scans, adaptor.scans);

        monitor.tick = 2;
        rejectB(monitor);
        assertEquals(scans + 1, adaptor.scans);
        rejectB(monitor);
        assertEquals(scans + 1, adaptor.scans);

        // without a server tick, every rejection rescans
        monitor.tick = Integer.MIN_VALUE;
        rejectB(monitor);
        rejectB(monitor);
        assertEquals(scans + 3, adaptor.scans);
    }

    @Test
    public void successfulInsertRescans() {
        final IInventory inv = new InventoryBasic("test", false, 2);
        final CountingAdaptor adaptor = new CountingAdaptor(inv);
        final MEMonitorIInventory monitor = new MEMonitorIInventory(adaptor);
        monitor.setMode(StorageFilter.NONE);
        monitor.onTick();
        final int scans = adaptor.scans;
        final RecordingReceiver receiver = new RecordingReceiver();
        monitor.addListener(receiver, null);

        final IAEItemStack a = AEItemStack.create(new ItemStack(ITEM_A, 10));
        assertNull(monitor.injectItems(a, Actionable.MODULATE, null));

        assertEquals(scans + 1, adaptor.scans);
        assertEquals(10, monitor.getAvailableItem(a, 0).getStackSize());
        assertEquals(10, receiver.total);

        // the next tick must not report the insert again
        monitor.onTick();
        assertEquals(10, receiver.total);
    }

    @Test
    public void rejectedInsertPicksUpOutsideChangeOncePerTick() {
        final IInventory inv = new InventoryBasic("test", false, 1);
        inv.setInventorySlotContents(0, new ItemStack(ITEM_A, 64));
        final TickedMonitor monitor = new TickedMonitor(new AdaptorIInventory(inv));
        monitor.setMode(StorageFilter.NONE);
        monitor.tick = 1;
        monitor.onTick();
        final RecordingReceiver receiver = new RecordingReceiver();
        monitor.addListener(receiver, null);
        final IAEItemStack a = AEItemStack.create(new ItemStack(ITEM_A, 1));

        monitor.tick = 2;
        inv.getStackInSlot(0).stackSize = 32;
        rejectB(monitor);
        assertEquals(-32, receiver.total);
        assertEquals(32, monitor.getAvailableItem(a, 0).getStackSize());

        // a second rejection in the same tick does not rescan
        inv.getStackInSlot(0).stackSize = 16;
        rejectB(monitor);
        assertEquals(-32, receiver.total);

        monitor.onTick();
        assertEquals(-48, receiver.total);
        assertEquals(16, monitor.getAvailableItem(a, 0).getStackSize());
    }

    private static void rejectB(MEMonitorIInventory monitor) {
        final IAEItemStack left = monitor
                .injectItems(AEItemStack.create(new ItemStack(ITEM_B, 10)), Actionable.MODULATE, null);
        assertEquals(10, left.getStackSize());
    }

    private static final class TickedMonitor extends MEMonitorIInventory {

        int tick;

        TickedMonitor(InventoryAdaptor adaptor) {
            super(adaptor);
        }

        @Override
        protected int getCurrentTick() {
            return this.tick;
        }
    }

    private static final class CountingAdaptor extends AdaptorIInventory {

        int scans;

        CountingAdaptor(IInventory inv) {
            super(inv);
        }

        @Override
        public Iterator<ItemSlot> iterator() {
            this.scans++;
            return super.iterator();
        }
    }

    private static final class RecordingReceiver implements IMEMonitorHandlerReceiver<IAEStack<?>> {

        long total;

        @Override
        public boolean isValid(Object verificationToken) {
            return true;
        }

        @Override
        public void postChange(IBaseMonitor<IAEStack<?>> monitor, Iterable<IAEStack<?>> change,
                BaseActionSource actionSource) {
            for (IAEStack<?> stack : change) {
                this.total += stack.getStackSize();
            }
        }

        @Override
        public void onListUpdate() {}
    }
}
