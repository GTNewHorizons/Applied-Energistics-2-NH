package thaumicenergistics.common.container;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.Test;

public class ArcaneCraftingGridTest {

    private final InventoryBasic grid = new InventoryBasic("test", false, 9);

    @Test
    public void replenishesConsumedCellWithoutReturningHousingOrConsumingReplacement() {
        ItemStack cell = new ItemStack(new Item());
        ItemStack replacement = cell.copy();
        ItemStack cards = new ItemStack(new Item(), 3);
        grid.setInventorySlotContents(0, cell);
        grid.setInventorySlotContents(4, cards);
        ArcaneCraftingGrid crafting = new ArcaneCraftingGrid(grid);
        grid.decrStackSize(0, 1);

        crafting.consume(ingredient -> {
            assertSame(cell, ingredient);
            return replacement;
        }, ingredient -> {
            assertSame(cards, ingredient);
            return null;
        }, item -> fail());

        assertSame(replacement, grid.getStackInSlot(0));
        assertEquals(1, replacement.stackSize);
        assertEquals(2, cards.stackSize);
    }

    @Test
    public void leavesConsumedSlotsEmptyWhenNetworkHasNoReplacement() {
        grid.setInventorySlotContents(3, new ItemStack(new Item()));
        grid.setInventorySlotContents(8, new ItemStack(new Item()));
        ArcaneCraftingGrid crafting = new ArcaneCraftingGrid(grid);
        grid.decrStackSize(3, 1);
        crafting.consume(ingredient -> null, ingredient -> null, item -> fail());
        assertNull(grid.getStackInSlot(3));
        assertNull(grid.getStackInSlot(8));
    }

    @Test
    public void leavesHousingInGridWithoutRequestingAnotherCell() {
        ItemStack housing = new ItemStack(new Item());
        grid.setInventorySlotContents(1, new ItemStack(new Item()));
        new ArcaneCraftingGrid(grid).consume(ingredient -> {
            fail("A housing already occupies the slot");
            return null;
        }, ingredient -> housing, item -> fail());
        assertSame(housing, grid.getStackInSlot(1));
    }

    @Test
    public void dropsRemainderInsteadOfReplacingStackedInputs() {
        ItemStack ingredients = new ItemStack(new Item(), 3);
        ItemStack remainder = new ItemStack(new Item());
        grid.setInventorySlotContents(2, ingredients);
        List<ItemStack> drops = new ArrayList<>();
        new ArcaneCraftingGrid(grid).consume(ingredient -> null, ingredient -> remainder, drops::add);
        assertSame(ingredients, grid.getStackInSlot(2));
        assertEquals(2, ingredients.stackSize);
        assertEquals(1, drops.size());
        assertSame(remainder, drops.get(0));
    }
}
