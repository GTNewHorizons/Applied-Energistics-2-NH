package com.github.vfyjxf.nee.container;

import static appeng.container.slot.SlotRestrictedInput.PlacableItemType.ENCODED_PATTERN;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.github.vfyjxf.nee.block.tile.TilePatternInterface;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.container.AEBaseContainer;
import appeng.container.ContainerNull;
import appeng.container.guisync.GuiSync;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotDisabled;
import appeng.container.slot.SlotRestrictedInput;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.IAEAppEngInventory;
import appeng.tile.inventory.InvOperation;
import appeng.util.Platform;

public class ContainerPatternInterface extends AEBaseContainer implements IAEAppEngInventory {

    private final AppEngInternalInventory patterns;
    private final SlotRestrictedInput[] patternSlots = new SlotRestrictedInput[9];
    private final AppEngSlot[] recipeSlots = new AppEngSlot[10];

    @GuiSync(0)
    private int selectedSlotIndex = -1;

    public ContainerPatternInterface(InventoryPlayer playerInventory, TilePatternInterface tile) {
        super(playerInventory, tile);
        AppEngInternalInventory recipeInv = tile.getGirdInventory();
        this.patterns = tile.getPatternInventory();

        for (int i = 0; i < patterns.getSizeInventory(); i++) {
            addSlotToContainer(
                    patternSlots[i] = new SlotRestrictedInput(
                            ENCODED_PATTERN,
                            patterns,
                            i,
                            8 + 18 * i,
                            90 + 5,
                            playerInventory) {

                        @Override
                        public boolean isItemValid(ItemStack i) {
                            return false;
                        }

                        @Override
                        public boolean canTakeStack(EntityPlayer par1EntityPlayer) {
                            return false;
                        }
                    });
        }

        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                this.addSlotToContainer(
                        recipeSlots[x + y * 3] = new SlotDisabled(recipeInv, x + y * 3, 29 + x * 18, 30 + y * 18));
            }
        }

        this.addSlotToContainer(recipeSlots[9] = new SlotDisabled(recipeInv, 9, 126, 48));

        this.bindPlayerInventory(playerInventory, 0, 184 - 69);
    }

    @Override
    public void onContainerClosed(EntityPlayer playerIn) {
        super.onContainerClosed(playerIn);
        clearRecipe();
    }

    @Override
    public boolean canInteractWith(EntityPlayer playerIn) {
        return isValidContainer();
    }

    public Slot getSelectedSlot() {
        return selectedSlotIndex >= 0 && selectedSlotIndex < patternSlots.length ? patternSlots[selectedSlotIndex]
                : null;
    }

    public int getSelectedSlotIndex() {
        return selectedSlotIndex;
    }

    public void setSelectedSlotIndex(int index) {
        this.selectedSlotIndex = index;

        if (Platform.isServer()) {
            updateRecipe();
        }

        this.detectAndSendChanges();
    }

    private void updateRecipe() {
        Slot slot = getSelectedSlot();
        ItemStack stack = slot == null ? null : slot.getStack();
        if (stack == null || !(stack.getItem() instanceof ICraftingPatternItem pattern)) {
            clearRecipe();
            return;
        }

        var world = getTileEntity().getWorldObj();
        ICraftingPatternDetails details = pattern.getPatternForItem(stack, world);
        if (details == null || !details.isCraftable() || details.getOutputs().length == 0) {
            clearRecipe();
            return;
        }

        IAEItemStack[] inputs = details.getInputs();
        if (inputs.length != 9) {
            clearRecipe();
            return;
        }

        InventoryCrafting grid = new InventoryCrafting(new ContainerNull(), 3, 3);
        for (int i = 0; i < inputs.length; i++) {
            ItemStack input = inputs[i] == null ? null : inputs[i].getItemStack();
            recipeSlots[i].putStack(input);
            grid.setInventorySlotContents(i, input);
        }
        recipeSlots[9].putStack(details.getOutput(grid, world));
    }

    public void removeCurrentRecipe() {
        Slot patternSlot = this.getSelectedSlot();
        if (patternSlot != null && patternSlot.getHasStack()) {
            patternSlot.putStack(null);
            clearRecipe();
        }
        this.detectAndSendChanges();
    }

    private void clearRecipe() {
        for (Slot slot : this.recipeSlots) {
            slot.putStack(null);
        }
    }

    @Override
    public void saveChanges() {}

    @Override
    public void onChangeInventory(IInventory inv, int slot, InvOperation mc, ItemStack removedStack,
            ItemStack newStack) {}
}
