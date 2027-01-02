package appeng.recipes.game;

import static org.junit.Assert.*;

import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import appeng.api.config.FuzzyMode;
import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.ICellWorkbenchItem;
import appeng.container.ContainerNull;
import cpw.mods.fml.common.gameevent.PlayerEvent.ItemCraftedEvent;

public class CellUpgradeRecipeTest {

    private final CellUpgradeRecipe recipe = new CellUpgradeRecipe();
    private final InventoryCrafting grid = new InventoryCrafting(new ContainerNull(), 3, 3);
    private final ItemStack cell = new ItemStack(new Cell());
    private final ItemStack card = new ItemStack(new Card(), 3, 1);

    public CellUpgradeRecipeTest() {
        cell.setTagCompound(new NBTTagCompound());
        cell.getTagCompound().setInteger("contents", 42);
        cell.getTagCompound().setInteger("slot1", 3);
        grid.setInventorySlotContents(4, cell);
        grid.setInventorySlotContents(0, card);
    }

    @Test
    public void findsTheOriginalCellAndCardWhenLookingUpTheResult() {
        ItemStack output = recipe.getCraftingResult(grid);
        ItemStack unchanged = output.copy();
        assertTrue(
                recipe.getUpgradeInputs(output).stream().anyMatch(
                        inputs -> ItemStack.areItemStacksEqual(cell, inputs.getStackInSlot(0))
                                && inputs.getStackInSlot(1).getItemDamage() == card.getItemDamage()
                                && ItemStack.areItemStacksEqual(output, recipe.getCraftingResult(inputs))));
        assertTrue(ItemStack.areItemStacksEqual(unchanged, output));
    }

    @Test
    public void findsUpgradeForZeroCountBookmarkResult() {
        cell.getTagCompound().removeTag("slot1");
        cell.getTagCompound().removeTag("contents");
        card.setItemDamage(64);
        ItemStack bookmarked = recipe.getCraftingResult(grid);
        bookmarked.stackSize = 0;
        var inputs = recipe.getUpgradeInputs(bookmarked);
        assertEquals(1, inputs.size());
        assertTrue(ItemStack.areItemStacksEqual(cell, inputs.get(0).getStackInSlot(0)));
        assertEquals(64, inputs.get(0).getStackInSlot(1).getItemDamage());
        assertEquals(0, bookmarked.stackSize);
    }

    @Test
    public void returnsEveryCardOnlyForTheMatchingDisassembly() {
        ItemStack component = new ItemStack(new Item());
        CellDisassemblyHandler handler = new CellDisassemblyHandler(stack -> component);
        assertTrue(handler.getReturnedCards(grid, component).isEmpty());
        grid.setInventorySlotContents(0, null);
        assertTrue(handler.getReturnedCards(grid, new ItemStack(new Item())).isEmpty());
        cell.getTagCompound().setInteger("slot2", 2);
        var cards = handler.getReturnedCards(grid, component);
        assertEquals(2, cards.size());
        assertEquals(3, cards.get(0).getItemDamage());
        assertEquals(2, cards.get(1).getItemDamage());
        assertEquals(1, cards.get(0).stackSize);
        assertTrue(CellDisassemblyHandler.returnToAssembler(grid, cards));
        assertEquals(1, cards.get(0).stackSize);
        assertSame(cell, grid.getStackInSlot(4));
        grid.decrStackSize(0, 1);
        grid.decrStackSize(1, 1);
        assertEquals(1, grid.getStackInSlot(0).stackSize);
        assertEquals(1, grid.getStackInSlot(1).stackSize);
    }

    @Test
    public void doesNotPartiallyReturnCardsWhenTheGridIsTooSmall() {
        InventoryBasic small = new InventoryBasic("test", false, 2);
        small.setInventorySlotContents(1, cell);
        assertFalse(CellDisassemblyHandler.returnToAssembler(small, List.of(card, card)));
        assertNull(small.getStackInSlot(0));
        assertSame(cell, small.getStackInSlot(1));
        assertEquals(3, card.stackSize);
    }

    @Test
    public void handlesCellsWithoutAnUpgradeInventory() {
        ItemStack unsupported = new ItemStack(new Cell() {

            @Override
            public IInventory getUpgradesInventory(ItemStack stack) {
                return null;
            }
        });
        grid.setInventorySlotContents(4, unsupported);
        assertNull(recipe.getCraftingResult(grid));
        assertTrue(recipe.getUpgradeInputs(unsupported).isEmpty());
        grid.setInventorySlotContents(0, null);
        ItemStack component = new ItemStack(new Item());
        assertTrue(new CellDisassemblyHandler(s -> component).getReturnedCards(grid, component).isEmpty());
    }

    @Test
    public void doesNotSuggestRecipesThatMoveCardsIntoEarlierSlots() {
        assertTrue(recipe.getUpgradeInputs(cell).isEmpty());
    }

    @Test
    public void fillsGapsInGridOrderWithoutChangingInputs() {
        grid.setInventorySlotContents(8, new ItemStack(new Card(), 1, 2));
        ItemStack result = recipe.getCraftingResult(grid);
        assertEquals(1, result.stackSize);
        assertEquals(42, result.getTagCompound().getInteger("contents"));
        assertEquals(1, result.getTagCompound().getInteger("slot0"));
        assertEquals(3, result.getTagCompound().getInteger("slot1"));
        assertEquals(2, result.getTagCompound().getInteger("slot2"));
        assertFalse(cell.getTagCompound().hasKey("slot0"));
        assertEquals(3, card.stackSize);
    }

    @Test
    public void rejectsInvalidCombinationsWithoutPartialChanges() {
        grid.setInventorySlotContents(1, card.copy());
        assertNull(recipe.getCraftingResult(grid));
        grid.setInventorySlotContents(1, cell.copy());
        assertNull(recipe.getCraftingResult(grid));
        grid.setInventorySlotContents(1, new ItemStack(new Item()));
        assertNull(recipe.getCraftingResult(grid));
        grid.setInventorySlotContents(1, new ItemStack(new Card(), 1, 2));
        grid.setInventorySlotContents(2, new ItemStack(new Card(), 1, 4));
        assertNull(recipe.getCraftingResult(grid));
        assertFalse(cell.getTagCompound().hasKey("slot0"));
    }

    @Test
    public void consumesOnlyTheUpgradedCellBeforeContainerReturns() {
        recipe.onCrafted(new ItemCraftedEvent(null, cell.copy(), grid));
        assertSame(cell, grid.getStackInSlot(4));
        recipe.onCrafted(new ItemCraftedEvent(null, recipe.getCraftingResult(grid), grid));
        assertNull(grid.getStackInSlot(4));
        assertSame(card, grid.getStackInSlot(0));
    }

    @Test
    public void skipsHousingWhenShiftClickHasAlreadyMovedTheOutput() {
        ItemStack result = recipe.getCraftingResult(grid);
        result.stackSize = 0;
        recipe.onCrafted(new ItemCraftedEvent(null, result, grid));
        assertNull(grid.getStackInSlot(4));
    }

    private static class Card extends Item implements IUpgradeModule {

        public Upgrades getType(ItemStack stack) {
            return Upgrades.FUZZY;
        }
    }

    private static class Cell extends Item implements ICellWorkbenchItem {

        public boolean hasContainerItem(ItemStack stack) {
            return true;
        }

        public boolean isEditable(ItemStack stack) {
            return true;
        }

        public IInventory getUpgradesInventory(ItemStack stack) {
            NBTTagCompound tag = stack.getTagCompound();
            class Cards extends InventoryBasic {

                private boolean loading = true;

                Cards() {
                    super("cards", false, 3);
                    for (int i = 0; i < getSizeInventory(); i++) {
                        if (tag.hasKey("slot" + i)) {
                            setInventorySlotContents(i, new ItemStack(new Card(), 1, tag.getInteger("slot" + i)));
                        }
                    }
                    loading = false;
                }

                public boolean isItemValidForSlot(int slot, ItemStack item) {
                    if (item.stackSize != 1) return false;
                    for (int i = 0; i < getSizeInventory(); i++) {
                        if (tag.getInteger("slot" + i) == item.getItemDamage()) return false;
                    }
                    return true;
                }

                public void markDirty() {
                    if (loading) return;
                    for (int i = 0; i < getSizeInventory(); i++) {
                        ItemStack item = getStackInSlot(i);
                        if (item == null) tag.removeTag("slot" + i);
                        else tag.setInteger("slot" + i, item.getItemDamage());
                    }
                }
            }
            return new Cards();
        }

        public FuzzyMode getFuzzyMode(ItemStack stack) {
            return FuzzyMode.IGNORE_ALL;
        }

        public void setFuzzyMode(ItemStack stack, FuzzyMode mode) {}
    }
}
