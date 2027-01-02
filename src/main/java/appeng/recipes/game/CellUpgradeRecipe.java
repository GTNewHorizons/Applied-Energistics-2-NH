package appeng.recipes.game;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.World;

import org.jspecify.annotations.Nullable;

import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.ICellWorkbenchItem;
import appeng.container.ContainerNull;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.ItemCraftedEvent;

public final class CellUpgradeRecipe implements IRecipe {

    @Override
    public boolean matches(InventoryCrafting grid, World world) {
        return getCraftingResult(grid) != null;
    }

    @Override
    public @Nullable ItemStack getCraftingResult(InventoryCrafting grid) {
        return upgrade(grid);
    }

    private static @Nullable ItemStack upgrade(IInventory grid) {
        ItemStack cell = null;
        int cards = 0;
        for (int i = 0; i < grid.getSizeInventory(); i++) {
            ItemStack stack = grid.getStackInSlot(i);
            if (stack == null) continue;
            if (stack.getItem() instanceof ICellWorkbenchItem workbenchItem) {
                if (cell != null || !workbenchItem.isEditable(stack)) return null;
                if (stack.stackSize > 1 && stack.getItem().hasContainerItem(stack)) return null;
                cell = stack;
            } else if (stack.getItem() instanceof IUpgradeModule module && module.getType(stack) != null) {
                cards++;
            } else {
                return null;
            }
        }
        if (cell == null || cards == 0) return null;

        ItemStack result = cell.copy();
        result.stackSize = 1;
        IInventory upgrades = ((ICellWorkbenchItem) result.getItem()).getUpgradesInventory(result);
        if (upgrades == null || cards > upgrades.getSizeInventory()) return null;
        for (int i = 0; i < grid.getSizeInventory(); i++) {
            ItemStack stack = grid.getStackInSlot(i);
            if (stack == null || stack == cell) continue;
            ItemStack card = stack.copy();
            card.stackSize = 1;
            int slot = 0;
            while (slot < upgrades.getSizeInventory()
                    && (upgrades.getStackInSlot(slot) != null || !upgrades.isItemValidForSlot(slot, card))) {
                slot++;
            }
            if (slot == upgrades.getSizeInventory()) return null;
            upgrades.setInventorySlotContents(slot, card);
            upgrades.markDirty();
        }
        return result;
    }

    public List<InventoryCrafting> getUpgradeInputs(ItemStack output) {
        if (!(output.getItem() instanceof ICellWorkbenchItem cell) || !cell.isEditable(output)) return List.of();
        ItemStack target = output.copy();
        target.stackSize = 1;
        IInventory installed = cell.getUpgradesInventory(target);
        if (installed == null) return List.of();

        List<InventoryCrafting> inputs = new ArrayList<>();
        for (int slot = 0; slot < installed.getSizeInventory(); slot++) {
            ItemStack card = installed.getStackInSlot(slot);
            if (card == null) continue;

            ItemStack original = target.copy();
            IInventory upgrades = cell.getUpgradesInventory(original);
            if (upgrades == null || slot >= upgrades.getSizeInventory()) continue;
            upgrades.setInventorySlotContents(slot, null);
            upgrades.markDirty();

            InventoryCrafting grid = new InventoryCrafting(new ContainerNull(), 3, 3);
            grid.setInventorySlotContents(0, original);
            grid.setInventorySlotContents(1, card.copy());
            if (ItemStack.areItemStacksEqual(target, getCraftingResult(grid))) inputs.add(grid);
        }
        return inputs;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCrafted(ItemCraftedEvent event) {
        if (event.crafting == null || !(event.crafting.getItem() instanceof ICellWorkbenchItem)) return;
        for (int i = 0; i < event.craftMatrix.getSizeInventory(); i++) {
            ItemStack input = event.craftMatrix.getStackInSlot(i);
            if (input == null || input.getItem() != event.crafting.getItem()
                    || !input.getItem().hasContainerItem(input)) {
                continue;
            }
            ItemStack expected = upgrade(event.craftMatrix);
            if (expected != null && expected.isItemEqual(event.crafting)
                    && ItemStack.areItemStackTagsEqual(expected, event.crafting)) {
                // Consume the cell before the crafting grid returns its housing.
                event.craftMatrix.decrStackSize(i, 1);
                return;
            }
        }
    }

    @Override
    public int getRecipeSize() {
        return 2;
    }

    @Override
    public @Nullable ItemStack getRecipeOutput() {
        return null;
    }
}
