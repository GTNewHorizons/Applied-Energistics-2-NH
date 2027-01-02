package thaumicenergistics.common.container;

import java.util.function.Consumer;
import java.util.function.Function;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

final class ArcaneCraftingGrid {

    private final IInventory grid;
    private final ItemStack[] inputs;

    ArcaneCraftingGrid(IInventory grid) {
        this.grid = grid;
        // A crafting handler can consume an ingredient before the terminal replenishes its slot.
        inputs = new ItemStack[grid.getSizeInventory()];
        for (int i = 0; i < inputs.length; i++) inputs[i] = grid.getStackInSlot(i);
    }

    void consume(Function<ItemStack, ItemStack> replenish, Function<ItemStack, ItemStack> getRemainder,
            Consumer<ItemStack> drop) {
        for (int slot = 0; slot < grid.getSizeInventory(); slot++) {
            ItemStack current = grid.getStackInSlot(slot);
            if (current != null) {
                ItemStack remainder = getRemainder.apply(current);
                if (current.stackSize > 1) {
                    grid.decrStackSize(slot, 1);
                    if (remainder != null) drop.accept(remainder);
                    continue;
                }
                if (remainder != null) {
                    grid.setInventorySlotContents(slot, remainder);
                    continue;
                }
            }
            ItemStack ingredient = current != null ? current : inputs[slot];
            if (ingredient == null) continue;
            ItemStack replacement = replenish.apply(ingredient);
            if (!ItemStack.areItemStacksEqual(current, replacement)) {
                grid.setInventorySlotContents(slot, replacement);
            }
        }
    }
}
