package appeng.integration.modules.NEIHelpers;

import static net.minecraft.util.EnumChatFormatting.GRAY;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.AEApi;
import appeng.api.implementations.items.IStorageCell;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.client.render.StackSizeRenderer;
import appeng.core.AEConfig;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;
import appeng.me.storage.CellInventoryHandler;
import appeng.util.Platform;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.api.IRecipeOverlayRenderer;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IUsageHandler;

public class NEICellViewHandler implements IUsageHandler {

    public static class ViewItemStack {

        public PositionedStack stack;
        public long stackSize;
        public IAEStack<?> aeStack;

        public ViewItemStack(PositionedStack stack, long stackSize, IAEStack<?> aeStack) {
            this.stack = stack;
            this.stackSize = stackSize;
            this.aeStack = aeStack;
        }

        /**
         * Draws the amount the way the terminal does, same text and same font size.
         */
        public void drawAmount(FontRenderer font) {
            if (this.stackSize > 1 || (this.stackSize > 0 && this.aeStack.isFluid())) {
                StackSizeRenderer.drawStackSize(
                        this.stack.relx,
                        this.stack.rely,
                        this.aeStack,
                        this.stackSize,
                        font,
                        AEConfig.instance.getTerminalFontSize());
            }
        }

        /**
         * The amount for the hover tooltip, with the fluid unit when it's a fluid.
         */
        public String formatAmount() {
            return this.aeStack.isFluid() ? NumberFormatUtil.formatFluid(this.stackSize)
                    : NumberFormatUtil.formatNumber(this.stackSize);
        }
    }

    /**
     * A stack NEI draws without its amount. The handler draws the amount itself with
     * {@link ViewItemStack#drawAmount(FontRenderer)}, so it looks like the terminal, while NEI keeps the real amount
     * for bookmarks and recipe transfer.
     */
    public static class AmountlessPositionedStack extends PositionedStack {

        public AmountlessPositionedStack(ItemStack stack, int x, int y) {
            super(stack, x, y, false);
        }

        @Override
        public void draw(int mousex, int mousey) {
            GuiContainerManager.drawItem(
                    this.relx + (this.width - 16) / 2,
                    this.rely + (this.height - 16) / 2,
                    this.item,
                    false,
                    "");
        }
    }

    /**
     * A view stack for {@code aeStack}. NEI gets the real amount on the item when it fits, the amount on screen always
     * comes from AE.
     */
    public static ViewItemStack createViewItemStack(IAEStack<?> aeStack, int x, int y, boolean saveStackSize) {
        final ItemStack stack = aeStack.isFluid() || saveStackSize ? aeStack.getItemStackForNEI()
                : aeStack.getItemStackForNEI(1);
        return stack != null
                ? new ViewItemStack(new AmountlessPositionedStack(stack.copy(), x, y), aeStack.getStackSize(), aeStack)
                : null;
    }

    private static final ResourceLocation SLOT_TEXTURE_LOCATION = new ResourceLocation(
            "nei",
            "textures/gui/recipe/catalyst_slot.png");
    private static final int OFFSET_X = 2;
    private static final int INFO_OFFSET_Y = 4;
    private static final int ITEMS_OFFSET_Y = INFO_OFFSET_Y + Minecraft.getMinecraft().fontRenderer.FONT_HEIGHT * 2 + 6;
    private static final int ROW_ITEM_NUM = 9;

    private final ArrayList<ViewItemStack> stacks = new ArrayList<>();
    private CellInventoryHandler cellHandler;

    @Override
    public IUsageHandler getUsageHandler(String inputId, Object... ingredients) {
        if (ingredients.length > 0 && ingredients[0] instanceof ItemStack ingredient
                && ingredient.getItem() instanceof IStorageCell sc
                && AEApi.instance().registries().cell()
                        .getCellInventory(ingredient, null, sc.getStackType()) instanceof CellInventoryHandler handler
                && handler.getTotalBytes() > 0) {
            this.cellHandler = handler;

            IItemList<IAEStack<?>> list = AEApi.instance().storage().createAEStackList();
            handler.getAvailableItems(list, appeng.util.IterationCounter.fetchNewId());

            List<IAEStack<?>> sortedStacks = new ArrayList<>();
            list.iterator().forEachRemaining(sortedStacks::add);
            sortedStacks.sort(Comparator.comparing(IAEStack::getStackSize, Comparator.reverseOrder()));

            stacks.clear();
            int count = 0;
            for (IAEStack<?> aes : sortedStacks) {
                final ViewItemStack viewStack = createViewItemStack(
                        aes,
                        OFFSET_X + count % ROW_ITEM_NUM * 18 + 1,
                        ITEMS_OFFSET_Y + count / ROW_ITEM_NUM * 18 + 1,
                        aes.getStackSize() < Integer.MAX_VALUE);
                if (viewStack == null) continue;
                stacks.add(viewStack);
                count++;
            }
            return this;
        }
        return null;
    }

    @Override
    public String getRecipeName() {
        return GuiText.CellView.getLocal();
    }

    @Override
    public int numRecipes() {
        return 1;
    }

    @Override
    public void drawBackground(int recipe) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(SLOT_TEXTURE_LOCATION);

        final Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        for (int i = 0; i < this.cellHandler.getTotalTypes(); i++) {
            final int line = i % ROW_ITEM_NUM;
            final int row = i / ROW_ITEM_NUM;
            tessellator.addVertexWithUV(OFFSET_X + 18 * (line + 1), ITEMS_OFFSET_Y + 18 * row, 0, 1, 0);
            tessellator.addVertexWithUV(OFFSET_X + 18 * line, ITEMS_OFFSET_Y + 18 * row, 0, 0, 0);
            tessellator.addVertexWithUV(OFFSET_X + 18 * line, ITEMS_OFFSET_Y + 18 * (row + 1), 0, 0, 1);
            tessellator.addVertexWithUV(OFFSET_X + 18 * (line + 1), ITEMS_OFFSET_Y + 18 * (row + 1), 0, 1, 1);
        }
        tessellator.draw();
    }

    @Override
    public void drawForeground(int recipe) {
        final FontRenderer fontRenderer = Minecraft.getMinecraft().fontRenderer;
        final String usedBytes = Platform.formatByteDouble(cellHandler.getUsedBytes());
        final String totalBytes = Platform.formatByteDouble(cellHandler.getTotalBytes());
        fontRenderer.drawString(
                usedBytes + " " + GuiText.Of.getLocal() + ' ' + totalBytes + ' ' + GuiText.BytesUsed.getLocal(),
                OFFSET_X,
                INFO_OFFSET_Y,
                ColorUtils.neiCellView.getColor());
        fontRenderer.drawString(
                NumberFormatUtil.formatNumber(cellHandler.getUsedTypes()) + " "
                        + GuiText.Of.getLocal()
                        + ' '
                        + NumberFormatUtil.formatNumber(cellHandler.getTotalTypes())
                        + ' '
                        + GuiText.Types.getLocal(),
                OFFSET_X,
                INFO_OFFSET_Y + fontRenderer.FONT_HEIGHT + 2,
                ColorUtils.neiCellView.getColor());

        for (ViewItemStack viewStack : this.stacks) {
            viewStack.drawAmount(fontRenderer);
        }
    }

    @Override
    public List<PositionedStack> getIngredientStacks(int recipe) {
        return new ArrayList<>();
    }

    @Override
    public List<PositionedStack> getOtherStacks(int recipe) {
        return this.stacks.stream().map(stack -> stack.stack).collect(Collectors.toList());
    }

    @Override
    public PositionedStack getResultStack(int recipe) {
        return null;
    }

    @Override
    public void onUpdate() {}

    @Override
    public boolean hasOverlay(GuiContainer gui, Container container, int recipe) {
        return false;
    }

    @Override
    public IRecipeOverlayRenderer getOverlayRenderer(GuiContainer gui, int recipe) {
        return null;
    }

    @Override
    public IOverlayHandler getOverlayHandler(GuiContainer gui, int recipe) {
        return null;
    }

    @Override
    public List<String> handleTooltip(GuiRecipe<?> gui, List<String> currenttip, int recipe) {
        return currenttip;
    }

    @Override
    public List<String> handleItemTooltip(GuiRecipe<?> gui, ItemStack stack, List<String> currenttip, int recipe) {
        if (stack == null) return currenttip;

        this.stacks.stream().filter(viewStack -> viewStack.stack.item.equals(stack)).findFirst().ifPresent(
                viewItemStack -> currenttip
                        .add(1, GRAY + GuiText.Stored.getLocal() + ": " + viewItemStack.formatAmount()));

        return currenttip;
    }

    @Override
    public boolean keyTyped(GuiRecipe<?> gui, char keyChar, int keyCode, int recipe) {
        return false;
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipe) {
        return false;
    }
}
