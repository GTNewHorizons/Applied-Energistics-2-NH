package appeng.recipes.game;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.storage.ICellWorkbenchItem;
import appeng.hooks.TickHandler;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.ItemCraftedEvent;

public final class CellDisassemblyHandler {

    private final Function<ItemStack, ItemStack> component;

    public CellDisassemblyHandler(Function<ItemStack, ItemStack> component) {
        this.component = component;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCrafted(ItemCraftedEvent event) {
        if (event.crafting == null || !(event.player.worldObj instanceof WorldServer world)) return;
        List<ItemStack> cards = getReturnedCards(event.craftMatrix, event.crafting);
        if (cards.isEmpty()) return;
        if (event.player == Platform.getPlayer(world)) {
            returnToAssembler(event.craftMatrix, cards);
            return;
        }
        InventoryAdaptor inventory = InventoryAdaptor.getAdaptor(event.player, ForgeDirection.UNKNOWN);
        for (ItemStack card : cards) {
            ItemStack remaining = inventory == null ? card : inventory.addItems(card);
            if (remaining != null) event.player.dropPlayerItemWithRandomChoice(remaining, false);
        }
        if (event.player instanceof EntityPlayerMP player && !(player instanceof FakePlayer)) {
            // Wait until the crafting slot consumes the cell and returns its housing.
            TickHandler.INSTANCE.addCallable(null, ignored -> {
                if (!player.isDead && player.openContainer != null) {
                    player.sendContainerToPlayer(player.openContainer);
                }
                return null;
            });
        }
    }

    List<ItemStack> getReturnedCards(IInventory grid, ItemStack output) {
        ItemStack input = null;
        for (int i = 0; i < grid.getSizeInventory(); i++) {
            ItemStack stack = grid.getStackInSlot(i);
            if (stack == null) continue;
            if (input != null || !(stack.getItem() instanceof ICellWorkbenchItem)) return List.of();
            input = stack;
        }
        if (input == null) return List.of();
        ItemStack expected = component.apply(input);
        if (expected == null || !output.isItemEqual(expected)) return List.of();
        IInventory upgrades = ((ICellWorkbenchItem) input.getItem()).getUpgradesInventory(input);
        List<ItemStack> cards = new ArrayList<>();
        for (int i = 0; i < upgrades.getSizeInventory(); i++) {
            ItemStack card = upgrades.getStackInSlot(i);
            if (card != null) cards.add(card.copy());
        }
        return cards;
    }

    static void returnToAssembler(IInventory grid, List<ItemStack> cards) {
        int slot = 0;
        for (ItemStack card : cards) {
            while (grid.getStackInSlot(slot) != null) slot++;
            // AE consumes one item per occupied slot before it collects the remaining stacks.
            card.stackSize++;
            grid.setInventorySlotContents(slot++, card);
        }
    }
}
