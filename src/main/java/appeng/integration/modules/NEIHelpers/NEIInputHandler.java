package appeng.integration.modules.NEIHelpers;

import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.jspecify.annotations.NonNull;
import org.lwjgl.input.Keyboard;

import com.github.vfyjxf.nee.utils.ItemUtils;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.client.ActionKey;
import appeng.client.gui.implementations.GuiCellWorkbench;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.client.gui.implementations.GuiStorageBus;
import appeng.client.input.KeyBindingHelper;
import appeng.core.CommonHelper;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketWirelessCrafting;
import appeng.integration.modules.NEI;
import appeng.util.PlayerInventoryUtil;
import codechicken.lib.gui.GuiDraw;
import codechicken.nei.ItemPanels;
import codechicken.nei.KeyManager;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.api.IGuiContainerOverlay;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.bookmark.SortableGroup;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerInputHandler;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;

public class NEIInputHandler implements IContainerInputHandler {

    private List<ItemStack> draggedBookmarkGroup;

    @Override
    public boolean keyTyped(@NonNull GuiContainer gui, char keyChar, int keyCode) {
        if (!(gui instanceof GuiMEMonitorable terminal) || !NEIClientConfig.isLoaded()
                || terminal.isSearchFieldManuallyFocused()
                || NEI.searchField.focused()) {
            return false;
        }

        if (craftFromKey(gui, keyCode)) return true;

        if (GuiContainerManager.getStackMouseOver(gui) == null) {
            return false;
        }

        if (keyCode == Keyboard.KEY_NONE || keyCode == Keyboard.KEY_ESCAPE
                || (keyCode != KeyManager.getKeyCode("recipe.recipe")
                        && keyCode != KeyManager.getKeyCode("recipe.usage"))) {
            return false;
        }

        // Run the normal NEI handlers before the terminal's search field can consume the key.
        GuiContainerManager.getManager(gui).lastKeyTyped(keyCode, keyChar);
        // A missing recipe must not turn the shortcut into search text either.
        return true;
    }

    @Override
    public void onKeyTyped(GuiContainer gui, char keyChar, int keyID) {}

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char keyChar, int keyCode) {
        // Give other screens (e.g. creative inventory) first chance to handle text input.
        if (!(gui instanceof GuiMEMonitorable) && NEIClientConfig.isLoaded() && craftFromKey(gui, keyCode)) return true;

        ItemStack stack = GuiContainerManager.getStackMouseOver(gui);
        if (stack == null) return false;
        Item item = stack.getItem();

        if (item instanceof ICraftingPatternItem pattern) {
            if (NEIClientConfig.isKeyHashDown("gui.pattern_view")) {
                return GuiUsageRecipe.openRecipeGui("pattern", stack);
            }

            ICraftingPatternDetails details = pattern.getPatternForItem(stack, Minecraft.getMinecraft().theWorld);
            if (details == null) return false;
            final var outputs = details.getCondensedAEOutputs();
            if (outputs.length == 0) return false;
            stack = outputs[0].getItemStackForNEI();

            if (NEIClientConfig.isKeyHashDown("recipe.recipe")) {
                return GuiCraftingRecipe.openRecipeGui("item", stack);
            }

            if (NEIClientConfig.isKeyHashDown("recipe.usage")) {
                return GuiUsageRecipe.openRecipeGui("item", stack);
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(GuiContainer gui, int mousex, int mousey, int button) {
        return NEIClientConfig.isLoaded()
                && CommonHelper.proxy.isActionKey(ActionKey.CRAFT_FROM_NEI, KeyBindingHelper.toInputCode(button))
                && craftFromPanel(gui, mousex, mousey, false);
    }

    private boolean craftFromKey(GuiContainer gui, int keyCode) {
        if (!CommonHelper.proxy.isActionKey(ActionKey.CRAFT_FROM_NEI, keyCode)
                || LayoutManager.getInputFocused() != null
                || LayoutManager.quantity.focused()
                || NEI.searchField.focused())
            return false;
        final var mouse = GuiDraw.getMousePosition();
        return craftFromPanel(gui, mouse.x, mouse.y, Keyboard.isRepeatEvent());
    }

    private boolean craftFromPanel(GuiContainer gui, int x, int y, boolean repeat) {
        final Minecraft mc = Minecraft.getMinecraft();
        final var player = mc.thePlayer;
        if (mc.currentScreen != gui || player == null || !GuiContainerManager.shouldShowTooltip(gui)) return false;

        final var panel = LayoutManager.instance().getWidgetUnderMouse(x, y);
        if (panel != ItemPanels.bookmarkPanel && panel != ItemPanels.itemPanel) return false;

        final ItemStack stack = panel.getStackMouseOver(x, y);
        if (stack == null) return false;

        // NEI overlays keep the original container open on the server.
        final GuiContainer parent = gui instanceof IGuiContainerOverlay overlay ? overlay.getFirstScreen() : gui;
        if (parent instanceof GuiMEMonitorable terminal)
            return terminal.requestCrafting(ItemUtils.toAEStack(stack), repeat);

        final var container = parent == null ? player.inventoryContainer : parent.inventorySlots;
        if (!PacketWirelessCrafting.canRequest(container)) return false;
        final var terminal = PlayerInventoryUtil.findWirelessCraftingTerminal(player);
        if (terminal == null) return false;
        if (!repeat) {
            NetworkHandler.instance
                    .sendToServer(new PacketWirelessCrafting(container.windowId, terminal, ItemUtils.toAEStack(stack)));
        }
        return true;
    }

    @Override
    public void onMouseClicked(GuiContainer gui, int mousex, int mousey, int button) {}

    @Override
    public void onMouseUp(GuiContainer gui, int mousex, int mousey, int button) {
        if (button != 0) return;

        if (this.draggedBookmarkGroup != null) {
            if (gui instanceof GuiStorageBus storageBus) {
                storageBus.handleBookmarkGroupDrop(mousex, mousey, this.draggedBookmarkGroup);
            } else if (gui instanceof GuiCellWorkbench cellWorkbench) {
                cellWorkbench.handleBookmarkGroupDrop(mousex, mousey, this.draggedBookmarkGroup);
            }
        }
        this.draggedBookmarkGroup = null;
    }

    @Override
    public boolean mouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {
        return false;
    }

    @Override
    public void onMouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {}

    @Override
    public void onMouseDragged(GuiContainer gui, int mousex, int mousey, int button, long heldTime) {
        final SortableGroup group = ItemPanels.bookmarkPanel.sortableGroup;
        if ((gui instanceof GuiStorageBus || gui instanceof GuiCellWorkbench) && group != null
                && this.draggedBookmarkGroup == null) {
            this.draggedBookmarkGroup = group.getBookmarkItems().stream().map(BookmarkItem::getItemStack)
                    .collect(Collectors.toList());
        }
    }
}
