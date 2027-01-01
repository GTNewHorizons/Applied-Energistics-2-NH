package appeng.client.gui.implementations;

import java.io.IOException;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import appeng.client.gui.GuiSub;
import appeng.client.gui.widgets.GuiScrollbar;
import appeng.client.gui.widgets.GuiSimpleImgButton;
import appeng.client.gui.widgets.IDropToFillTextField;
import appeng.client.gui.widgets.WrappedTextField;
import appeng.container.implementations.ContainerOreFilter;
import appeng.core.AELog;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;
import appeng.core.localization.Localization;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketValueConfig;
import appeng.helpers.IOreFilterable;
import appeng.integration.modules.NEI;
import appeng.util.partitionlist.OreFilterPartitionList;
import appeng.util.partitionlist.OreFilterPartitionList.OreFilterTextFormatter;

/** Editor for the ore dictionary filter of an {@link IOreFilterable}. */
public class GuiOreFilter extends GuiSub implements IDropToFillTextField {

    private static final int MAX_FILTER_CHARS = 4096;

    private static final int TEXT_X = 8;
    private static final int TEXT_Y = 35;
    private static final int TEXT_WIDTH = 224;
    private static final int TEXT_HEIGHT = 76;

    private static final int STATUS_X = 8;
    private static final int BUTTON_Y = 15;
    private static final int BOTTOM_TEXT_Y = TEXT_Y + TEXT_HEIGHT + 3;

    private static final int ICON_COPY = 197;
    private static final int ICON_PASTE = 130;
    private static final int ICON_CLEAR = 112;
    private static final int ICON_CHECK_OFF = 193;
    private static final int ICON_CHECK_ON = 177;
    private static final int ICON_SUBMIT = 7;
    private static final int ICON_SUBMIT_OK = 129;
    private static final int ICON_SUBMIT_FAILED = 128;

    private static final int DOUBLE_CLICK_TIME = 400;

    private final WrappedTextField textField;
    private boolean selecting;

    private GuiSimpleImgButton copyButton;
    private GuiSimpleImgButton pasteButton;
    private GuiSimpleImgButton clearButton;
    private GuiSimpleImgButton checkButton;
    private GuiSimpleImgButton submitButton;
    private GuiSimpleImgButton operatorButton;
    private OreFilterOperator operator = OreFilterOperator.OR;

    private String statusText = "";
    private String statusTooltip = "";
    private int statusColor;
    private int statusWidth;

    private boolean useNEIFilter = NEI.searchField.existsSearchField();
    private long lastClickTime;

    private String appliedFilter = "";

    public GuiOreFilter(final InventoryPlayer ip, final IOreFilterable obj) {
        super(new ContainerOreFilter(ip, obj));

        this.xSize = 256;
        this.ySize = BOTTOM_TEXT_Y + 14;
        this.statusColor = ColorUtils.guiTextColorGray.getColor();

        this.setScrollBar(new GuiScrollbar().setLeft(TEXT_X + TEXT_WIDTH + 4).setTop(TEXT_Y).setHeight(TEXT_HEIGHT));
        this.textField = new WrappedTextField(
                TEXT_WIDTH,
                TEXT_HEIGHT,
                this.getScrollBar(),
                NEI.searchField.existsSearchField() ? new OreFilterTextFormatter()::format : text -> text) {

            @Override
            public void onTextChange(final String oldText) {
                GuiOreFilter.this.onTextChanged();
            }
        };
        this.textField.setMaxStringLength(MAX_FILTER_CHARS);
    }

    @Override
    public void initGui() {
        super.initGui();

        this.copyButton = new GuiSimpleImgButton(
                this.guiLeft + 8,
                this.guiTop + BUTTON_Y,
                ICON_COPY,
                tooltip(GuiText.OreFilterCopy, GuiText.OreFilterCopyHint));
        this.pasteButton = new GuiSimpleImgButton(
                this.guiLeft + 28,
                this.guiTop + BUTTON_Y,
                ICON_PASTE,
                tooltip(GuiText.OreFilterPaste, GuiText.OreFilterPasteHint));
        this.clearButton = new GuiSimpleImgButton(
                this.guiLeft + 48,
                this.guiTop + BUTTON_Y,
                ICON_CLEAR,
                tooltip(GuiText.OreFilterClear, GuiText.OreFilterClearHint));
        this.checkButton = new GuiSimpleImgButton(
                this.guiLeft + 68,
                this.guiTop + BUTTON_Y,
                ICON_CHECK_OFF,
                tooltip(GuiText.OreFilterCheck, GuiText.OreFilterCheckHint));
        this.submitButton = new GuiSimpleImgButton(
                this.guiLeft + TEXT_X + TEXT_WIDTH - 16,
                this.guiTop + BUTTON_Y,
                ICON_SUBMIT,
                tooltip(GuiText.OreFilterSubmit, GuiText.OreFilterSubmitHint));

        this.operatorButton = new GuiSimpleImgButton(
                this.guiLeft + 88,
                this.guiTop + BUTTON_Y,
                0,
                GuiText.OreFilterOperatorHint.getLocal().replace("\\n", "\n")) {

            @Override
            public String getMessage() {
                return this.enabled ? super.getMessage() : GuiText.OreFilterRegexHint.getLocal().replace("\\n", "\n");
            }

            @Override
            protected void drawIcon(Minecraft mc) {
                String symbol = GuiOreFilter.this.operator.symbol;
                int x = this.xPosition + (this.width - mc.fontRenderer.getStringWidth(symbol) + 1) / 2;
                int y = this.yPosition + (this.height - mc.fontRenderer.FONT_HEIGHT + 1) / 2;
                mc.fontRenderer.drawString(symbol, x, y, ColorUtils.guiTextColorBlack.getColor());
            }
        };
        this.buttonList.add(this.copyButton);
        this.buttonList.add(this.pasteButton);
        this.buttonList.add(this.clearButton);
        this.buttonList.add(this.checkButton);
        this.buttonList.add(this.submitButton);
        this.buttonList.add(this.operatorButton);

        this.updateCheckButton();

        this.textField.x = this.guiLeft + TEXT_X;
        this.textField.y = this.guiTop + TEXT_Y;
        this.textField.setFocused(true);

        ((ContainerOreFilter) this.inventorySlots).setGui(this);

        this.syncNeiFilter();
        this.updateSubmitState();
    }

    @Override
    public void drawBG(final int offsetX, final int offsetY, final int mouseX, final int mouseY) {
        this.bindTexture("guis/renamer.png");
        this.drawTexturedModalRect(offsetX, offsetY, 0, 0, this.xSize, TEXT_Y);
        for (int y = TEXT_Y; y < BOTTOM_TEXT_Y; y += 16) {
            this.drawTexturedModalRect(offsetX, offsetY + y, 0, 16, this.xSize, Math.min(16, BOTTOM_TEXT_Y - y));
        }
        this.drawTexturedModalRect(offsetX, offsetY + BOTTOM_TEXT_Y, 0, 47, this.xSize, 14);

        int left = offsetX + TEXT_X;
        int top = offsetY + TEXT_Y;
        int track = offsetX + this.getScrollBar().getLeft();
        drawRect(left, top, left + TEXT_WIDTH, top + TEXT_HEIGHT, ColorUtils.oreFilterBackground.getColor());
        drawRect(
                track - 1,
                top - 1,
                track + this.getScrollBar().getWidth() + 1,
                top + TEXT_HEIGHT + 1,
                ColorUtils.oreFilterTrack.getColor());

        this.textField.drawTextBox();
    }

    @Override
    public void drawFG(final int offsetX, final int offsetY, final int mouseX, final int mouseY) {
        this.fontRendererObj
                .drawString(GuiText.OreFilterLabel.getLocal(), 8, 6, ColorUtils.guiTextColorGray.getColor());

        final String counter = this.getText().length() + "/" + MAX_FILTER_CHARS;
        final int counterColor = this.getText().length() >= MAX_FILTER_CHARS
                ? ColorUtils.oreFilterTextLengthFull.getColor()
                : ColorUtils.guiTextColorGray.getColor();
        final int counterWidth = this.fontRendererObj.getStringWidth(counter);
        this.fontRendererObj.drawString(counter, TEXT_X + TEXT_WIDTH - counterWidth - 1, BOTTOM_TEXT_Y, counterColor);

        if (!this.statusText.isEmpty()) {
            final int availableWidth = Math.max(0, this.xSize - 8 - counterWidth - 6 - STATUS_X);
            final String status = this.fontRendererObj.trimStringToWidth(this.statusText, availableWidth);
            this.statusWidth = this.fontRendererObj.getStringWidth(status);
            this.fontRendererObj.drawString(status, STATUS_X, BOTTOM_TEXT_Y, this.statusColor);
        } else {
            this.statusWidth = 0;
        }

        if (this.useNEIFilter) {
            final int color = ColorUtils.oreFilterNeiIndicator.getColor();
            final int left = TEXT_X - 1;
            final int right = TEXT_X + TEXT_WIDTH + 1;
            final int top = TEXT_Y - 1;
            final int bottom = TEXT_Y + TEXT_HEIGHT + 1;

            drawRect(left, top, right, top + 1, color);
            drawRect(left, bottom - 1, right, bottom, color);
            drawRect(left, top, left + 1, bottom, color);
            drawRect(right - 1, top, right, bottom, color);
        }

        // Draw the border before tooltips.
        if (this.useNEIFilter && this.checkButton.enabled) {
            this.drawPressedCheckButton();
        }
    }

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);

        if (!this.statusTooltip.isEmpty() && this.isOverStatus(mouseX, mouseY)) {
            this.drawTooltip(mouseX, mouseY, this.statusTooltip);
        }
    }

    private void drawPressedCheckButton() {
        final int x = this.checkButton.xPosition - this.guiLeft;
        final int y = this.checkButton.yPosition - this.guiTop;
        final int right = x + this.checkButton.width;
        final int bottom = y + this.checkButton.height;

        final int dark = ColorUtils.oreFilterPressedDark.getColor();
        final int light = ColorUtils.oreFilterPressedLight.getColor();

        drawRect(x, y, right, y + 1, dark);
        drawRect(x, y + 1, x + 1, bottom - 1, dark);
        drawRect(x + 1, bottom - 1, right, bottom, light);
        drawRect(right - 1, y + 1, right, bottom - 1, light);
    }

    private boolean isOverStatus(final int mouseX, final int mouseY) {
        final int left = this.guiLeft + STATUS_X;
        final int top = this.guiTop + BOTTOM_TEXT_Y - 1;

        return this.statusWidth > 0 && mouseX >= left
                && mouseX <= left + this.statusWidth
                && mouseY >= top
                && mouseY <= top + 10;
    }

    private static String tooltip(final Localization name, final Localization hint) {
        return name.getLocal() + "\n" + hint.getLocal();
    }

    @Override
    protected void actionPerformed(final GuiButton btn) {
        super.actionPerformed(btn);

        if (btn == this.copyButton) {
            GuiScreen.setClipboardString(this.getText());
        } else if (btn == this.pasteButton) {
            this.pasteFromClipboard();
        } else if (btn == this.clearButton) {
            this.textField.setText("");
            this.textField.setCursorPositionEnd();
        } else if (btn == this.checkButton) {
            this.toggleNeiFilter();
        } else if (btn == this.submitButton) {
            this.submit();
        } else if (btn == this.operatorButton) {
            this.operator = this.operator.next();
        }
        this.textField.setFocused(true);
    }

    private void toggleNeiFilter() {
        if (!NEI.searchField.existsSearchField()) return;

        this.useNEIFilter = !this.useNEIFilter;
        NEI.searchField.updateFilter();
        this.updateCheckButton();
    }

    private void updateCheckButton() {
        final boolean available = NEI.searchField.existsSearchField();

        this.checkButton.enabled = available;
        this.checkButton.setIconIndex(this.useNEIFilter ? ICON_CHECK_ON : ICON_CHECK_OFF);
    }

    @Override
    protected void keyTyped(final char character, final int key) {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            this.submit();
            return;
        }

        if (this.textField.textboxKeyTyped(character, key)) return;

        super.keyTyped(character, key);
    }

    @Override
    protected void mouseClicked(final int xCoord, final int yCoord, final int btn) {
        this.selecting = btn == 0 && this.textField.isMouseIn(xCoord, yCoord);
        // NEI can call setTextFieldValue during the parent click and cancel text selection.
        super.mouseClicked(xCoord, yCoord, btn);
        if (!this.selecting) return;

        if (NEI.searchField.existsSearchField()) {
            if (System.currentTimeMillis() - this.lastClickTime < DOUBLE_CLICK_TIME) {
                this.toggleNeiFilter();
            }
            this.lastClickTime = System.currentTimeMillis();
        }

        this.textField.placeCursor(xCoord, yCoord, GuiScreen.isShiftKeyDown());
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (selecting && button == 0) {
            this.textField.placeCursor(x, y, true);
            return;
        }
        super.mouseClickMove(x, y, button, elapsed);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        if (button == 0) selecting = false;
        super.mouseMovedOrUp(x, y, button);
    }

    @Override
    public void onGuiClosed() {
        this.textField.setFocused(false);
        super.onGuiClosed();

        if (this.useNEIFilter) {
            this.useNEIFilter = false;
            NEI.searchField.updateFilter();
        }
    }

    public void setFilterText(final String text) {
        final boolean hasLocalEdits = !this.getText().equals(this.appliedFilter);
        this.appliedFilter = text;

        if (!hasLocalEdits && !this.getText().equals(text)) {
            this.textField.setText(text, true);
            this.textField.setCursorPositionEnd();
            this.syncNeiFilter();
        }

        this.updateSubmitState();
    }

    public String getText() {
        return this.textField.getText();
    }

    public boolean useNEIFilter() {
        return this.useNEIFilter;
    }

    @Override
    public boolean isOverTextField(final int mousex, final int mousey) {
        return this.textField.isMouseIn(mousex, mousey);
    }

    @Override
    public void setTextFieldValue(final String displayName, final int mousex, final int mousey, final ItemStack stack) {
        this.selecting = false;
        this.lastClickTime = 0;
        final int[] ores = OreDictionary.getOreIDs(stack);
        if (ores.length == 0) return;

        final String oreName = OreDictionary.getOreName(ores[0]);

        final boolean rightClick = Mouse.isButtonDown(1);
        if (!rightClick && !Mouse.isButtonDown(0)) return;
        final String updated = this.operator.apply(this.getText(), oreName, rightClick, GuiScreen.isShiftKeyDown());
        if (updated.equals(this.getText()) || updated.length() > MAX_FILTER_CHARS) return;
        this.textField.setText(updated);
        this.textField.setCursorPositionEnd();
    }

    private void submit() {
        final String filter = this.getText();
        final OreFilterPartitionList.ParseResult result = OreFilterPartitionList.parse(filter);
        if (!result.isSuccess()) {
            this.setStatus(
                    GuiText.OreFilterParseError.getLocal(),
                    ColorUtils.oreFilterParseError.getColor(),
                    result.getError());
            this.submitButton.setIconIndex(ICON_SUBMIT_FAILED);
            return;
        }

        this.appliedFilter = filter;
        this.updateSubmitState();

        try {
            NetworkHandler.instance.sendToServer(new PacketValueConfig("OreFilter", this.appliedFilter));
        } catch (final IOException e) {
            AELog.debug(e);
        }
    }

    private void updateSubmitState() {
        final String filter = this.getText();
        this.operatorButton.enabled = !OreFilterPartitionList.isRegex(filter);

        if (filter.isEmpty() && this.appliedFilter.isEmpty()) {
            this.clearStatus();
            this.submitButton.setIconIndex(ICON_SUBMIT);
        } else if (!filter.equals(this.appliedFilter)) {
            this.setStatus(GuiText.OreFilterUnsaved.getLocal(), ColorUtils.guiTextColorGray.getColor());
            this.submitButton.setIconIndex(ICON_SUBMIT);
        } else {
            final OreFilterPartitionList.ParseResult result = OreFilterPartitionList.parse(filter);

            this.setStatus(
                    result.isSuccess() ? GuiText.OreFilterParseOk.getLocal() : GuiText.OreFilterParseError.getLocal(),
                    result.isSuccess() ? ColorUtils.oreFilterParseOk.getColor()
                            : ColorUtils.oreFilterParseError.getColor(),
                    result.getError());

            this.submitButton.setIconIndex(result.isSuccess() ? ICON_SUBMIT_OK : ICON_SUBMIT_FAILED);
        }
    }

    private void pasteFromClipboard() {
        String clipboard = WrappedTextField.clipboardText();
        if (clipboard.isEmpty()) return;

        this.textField.setText(clipboard);
        this.textField.setCursorPositionEnd();
    }

    private void onTextChanged() {
        this.updateSubmitState();
        this.syncNeiFilter();
    }

    private void syncNeiFilter() {
        if (!this.useNEIFilter) return;

        NEI.searchField.updateFilter();
    }

    private void setStatus(final String text, final int color) {
        this.setStatus(text, color, "");
    }

    private void setStatus(final String text, final int color, final String tooltip) {
        this.statusText = text;
        this.statusColor = color;
        this.statusTooltip = tooltip == null ? "" : tooltip;
    }

    private void clearStatus() {
        this.statusText = "";
        this.statusTooltip = "";
    }
}
