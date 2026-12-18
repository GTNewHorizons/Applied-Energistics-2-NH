package appeng.util.inv;

import java.util.Iterator;
import java.util.NoSuchElementException;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.google.common.collect.Iterators;
import com.gtnewhorizon.gtnhlib.capability.item.ItemIO;
import com.gtnewhorizon.gtnhlib.capability.item.ItemSink;
import com.gtnewhorizon.gtnhlib.item.FastImmutableItemStack;
import com.gtnewhorizon.gtnhlib.item.ImmutableItemStack;
import com.gtnewhorizon.gtnhlib.item.InsertionItemStack;
import com.gtnewhorizon.gtnhlib.item.InventoryItemSink;
import com.gtnewhorizon.gtnhlib.item.InventoryIterator;
import com.gtnewhorizon.gtnhlib.item.WrappedItemIO;
import com.gtnewhorizon.gtnhlib.util.ItemUtil;

import appeng.api.config.FuzzyMode;
import appeng.api.config.InsertionMode;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;

public class AdaptorItemIO extends InventoryAdaptor {

    private final ItemIO itemIO;
    private final @Nullable ForgeDirection side;

    public AdaptorItemIO(ItemIO itemIO) {
        this(itemIO, null);
    }

    public AdaptorItemIO(ItemIO itemIO, @Nullable ForgeDirection side) {
        this.itemIO = itemIO;
        this.side = side;
    }

    @Override
    public ItemStack removeItems(int amount, ItemStack filter, IInventoryDestination destination) {
        InventoryIterator iter = itemIO.sourceIterator();

        if (iter == null) return null;

        ItemStack out = null;

        while (iter.hasNext() && amount > 0) {
            ImmutableItemStack immutableStack = iter.next();

            if (immutableStack == null) continue;

            if (filter != null && !immutableStack.matches(filter)) continue;

            ItemStack stack = immutableStack.toStack();

            if (destination != null && !destination.canInsert(stack)) continue;

            if (out == null) {
                out = immutableStack.toStack(0);
            } else if (!immutableStack.matches(out)) continue;

            ItemStack extracted = iter.extract(amount, false);

            if (extracted != null) {
                out.stackSize += extracted.stackSize;
                amount -= extracted.stackSize;
            }
        }

        return out;
    }

    @Override
    public ItemStack simulateRemove(int amount, ItemStack filter, IInventoryDestination destination) {
        InventoryIterator iter = itemIO.sourceIterator();

        if (iter == null) return null;

        ItemStack out = null;

        while (iter.hasNext() && amount > 0) {
            ImmutableItemStack stack = iter.next();

            if (stack == null) continue;

            if (filter != null && !stack.matches(filter)) continue;
            if (destination != null && !destination.canInsert(stack.toStackFast())) continue;

            if (out == null) {
                out = stack.toStack(0);
            } else if (!stack.matches(out)) continue;

            int simulatedTransfer = Math.min(amount, stack.getStackSize());

            out.stackSize += simulatedTransfer;
            amount -= simulatedTransfer;
        }

        return out;
    }

    @Override
    public ItemStack removeSimilarItems(int amount, ItemStack fuzzyFilter, FuzzyMode fuzzyMode,
            IInventoryDestination destination) {
        InventoryIterator iter = itemIO.sourceIterator();

        if (iter == null) return null;

        ItemStack out = null;

        while (iter.hasNext() && amount > 0) {
            ImmutableItemStack immutableStack = iter.next();

            if (immutableStack == null) continue;

            ItemStack stack = immutableStack.toStack();

            if (out != null) {
                if (!Platform.isSameItemPrecise(out, stack)) continue;
            } else {
                if (fuzzyFilter != null && !Platform.isSameItemFuzzy(stack, fuzzyFilter, fuzzyMode)) continue;
            }

            if (destination != null && !destination.canInsert(stack)) continue;

            if (out == null) {
                out = immutableStack.toStack(0);
            }

            ItemStack extracted = iter.extract(amount, false);

            if (extracted != null) {
                out.stackSize += extracted.stackSize;
                amount -= extracted.stackSize;
            }
        }

        return out;
    }

    @Override
    public ItemStack simulateSimilarRemove(int amount, ItemStack fuzzyFilter, FuzzyMode fuzzyMode,
            IInventoryDestination destination) {
        InventoryIterator iter = itemIO.sourceIterator();

        if (iter == null) return null;

        ItemStack out = null;

        while (iter.hasNext() && amount > 0) {
            ImmutableItemStack immutableStack = iter.next();

            if (immutableStack == null) continue;

            ItemStack stack = immutableStack.toStack();

            if (out != null) {
                if (!Platform.isSameItemPrecise(out, stack)) continue;
            } else {
                if (fuzzyFilter != null && !Platform.isSameItemFuzzy(stack, fuzzyFilter, fuzzyMode)) continue;
            }

            if (destination != null && !destination.canInsert(stack)) continue;

            if (out == null) {
                out = immutableStack.toStack(0);
            }

            int simulatedTransfer = Math.min(amount, immutableStack.getStackSize());

            out.stackSize += simulatedTransfer;
            amount -= simulatedTransfer;
        }

        return out;
    }

    @Override
    public boolean canAcceptStructurally(ItemStack stack) {
        if (stack == null) return true;
        final ItemSink sink = this.itemIO instanceof WrappedItemIO wrapped ? wrapped.sink : null;
        if (sink instanceof InventoryItemSink inventorySink) {
            final IInventory inventory = inventorySink.inv;
            final ItemStack test = stack.copy();
            test.stackSize = 1;
            if (inventory instanceof ISidedInventory sided && this.side != null
                    && this.side != ForgeDirection.UNKNOWN) {
                final int ordinal = this.side.ordinal();
                final int[] slots = sided.getAccessibleSlotsFromSide(ordinal);
                if (slots != null) {
                    for (int slot : slots) {
                        if (sided.isItemValidForSlot(slot, test) && sided.canInsertItem(slot, test, ordinal)) {
                            return true;
                        }
                    }
                }
                return false;
            }
            for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
                if (inventory.isItemValidForSlot(slot, test)) return true;
            }
            return false;
        }
        return super.canAcceptStructurally(stack);
    }

    @Override
    public ItemStack addItems(ItemStack toBeAdded) {
        int rejected = itemIO.store(new FastImmutableItemStack(toBeAdded));

        return rejected == 0 ? null : ItemUtil.copyAmount(rejected, toBeAdded);
    }

    @Override
    public ItemStack addItems(ItemStack toBeAdded, InsertionMode insertionMode) {
        if (toBeAdded == null || toBeAdded.stackSize == 0) return null;
        if (insertionMode == InsertionMode.DEFAULT) return addItems(toBeAdded);

        ItemStack left = insertIntoEmptySlots(toBeAdded, itemIO.sinkIterator());
        if (left == null || insertionMode == InsertionMode.ONLY_EMPTY) return left;

        return addItems(left);
    }

    @Override
    public ItemStack simulateAdd(ItemStack toBeSimulated) {
        if (toBeSimulated == null || toBeSimulated.stackSize == 0) return null;

        InventoryIterator iter = itemIO.simulatedSinkIterator();
        if (iter == null) return toBeSimulated;

        InsertionItemStack insertion = new InsertionItemStack(new FastImmutableItemStack(toBeSimulated));

        while (iter.hasNext()) {
            ImmutableItemStack ignored = iter.next();

            insertion.set(iter.insert(insertion, false));

            if (insertion.isEmpty()) return null;
        }

        final ItemStack left = toBeSimulated.copy();
        left.stackSize = insertion.getStackSize();
        return left;
    }

    @Override
    public ItemStack simulateAdd(ItemStack toBeSimulated, InsertionMode insertionMode) {
        if (toBeSimulated == null || toBeSimulated.stackSize == 0) return null;
        if (insertionMode != InsertionMode.ONLY_EMPTY) return simulateAdd(toBeSimulated);

        return insertIntoEmptySlots(toBeSimulated, itemIO.simulatedSinkIterator());
    }

    private static @Nullable ItemStack insertIntoEmptySlots(ItemStack stack, @Nullable InventoryIterator iter) {
        if (iter == null) return stack;

        InsertionItemStack insertion = new InsertionItemStack(new FastImmutableItemStack(stack));

        while (iter.hasNext()) {
            ImmutableItemStack slot = iter.next();

            if (slot != null && !slot.isEmpty()) continue;

            insertion.set(iter.insert(insertion, false));

            if (insertion.isEmpty()) return null;
        }

        final ItemStack left = stack.copy();
        left.stackSize = insertion.getStackSize();
        return left;
    }

    @Override
    public boolean containsItems() {
        if (itemIO.getStoredItemsInSink(null).orElse(0) > 0) return true;

        InventoryIterator iter = itemIO.sinkIterator();

        if (iter != null) {
            while (iter.hasNext()) {
                if (iter.next() != null) return true;
            }
        }

        iter = itemIO.sourceIterator();

        if (iter != null) {
            while (iter.hasNext()) {
                if (iter.next() != null) return true;
            }
        }

        return false;
    }

    @Override
    public @NonNull Iterator<ItemSlot> iterator() {
        InventoryIterator source = itemIO.sourceIterator();
        InventoryIterator sink = itemIO.sinkIterator();

        if (source == null && sink == null) return Iterators.emptyIterator();

        return new Iterator<>() {

            private final ItemSlot slot = new ItemSlot();
            private int i = 0;

            @Override
            public boolean hasNext() {
                return (source != null && source.hasNext()) || (sink != null && sink.hasNext());
            }

            @Override
            public ItemSlot next() {
                if (source != null && source.hasNext()) {
                    ImmutableItemStack stack = source.next();

                    slot.setItemStack(stack == null ? null : stack.toStack());
                    slot.setExtractable(true);
                    slot.setSlot(i++);

                    return slot;
                }

                if (sink != null && sink.hasNext()) {
                    ImmutableItemStack stack = sink.next();

                    slot.setItemStack(stack == null ? null : stack.toStack());
                    slot.setExtractable(false);
                    slot.setSlot(i++);

                    return slot;
                }

                throw new NoSuchElementException();
            }
        };
    }
}
