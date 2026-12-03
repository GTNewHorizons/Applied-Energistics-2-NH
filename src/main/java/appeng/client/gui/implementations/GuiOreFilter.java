package appeng.client.gui.implementations;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import appeng.api.config.OreFilterMode;
import appeng.api.config.Settings;
import appeng.client.gui.GuiSub;
import appeng.client.gui.widgets.GuiImgButton;
import appeng.client.gui.widgets.IDropToFillTextField;
import appeng.client.gui.widgets.MEGuiTextField;
import appeng.container.implementations.ContainerOreFilter;
import appeng.core.AELog;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketSwitchGuis;
import appeng.core.sync.packets.PacketValueConfig;
import appeng.helpers.IOreFilterable;
import appeng.integration.modules.NEI;
import appeng.util.Platform;
import appeng.util.prioitylist.OreFilteredList;
import appeng.util.prioitylist.OreFilteredList.OreFilterTextFormatter;

public class GuiOreFilter extends GuiSub implements IDropToFillTextField {

    private MEGuiTextField textField;
    private GuiImgButton modeButton;

    private String checkedText;
    private OreFilterMode checkedMode;
    private List<String> errorLines = Collections.emptyList();

    private boolean useNEIFilter = false;
    private long lastclicktime;

    public GuiOreFilter(InventoryPlayer ip, IOreFilterable obj) {
        super(new ContainerOreFilter(ip, obj));
        this.xSize = 256;

        this.textField = new MEGuiTextField(231, 12) {

            @Override
            public void onTextChange(final String oldText) {
                final String text = getText();

                if (!text.equals(oldText)) {
                    ((ContainerOreFilter) inventorySlots).setFilter(text);
                    if (GuiOreFilter.this.useNEIFilter) {
                        NEI.searchField.updateFilter();
                    }
                }
            }
        };

        if (NEI.searchField.existsSearchField()) {
            this.textField.setFormatter(new OreFilterTextFormatter(this::getFilterMode));
        }
    }

    public OreFilterMode getFilterMode() {
        return ((ContainerOreFilter) this.inventorySlots).filterMode;
    }

    @Override
    protected void actionPerformed(final GuiButton btn) {
        super.actionPerformed(btn);

        if (btn == this.modeButton) {
            final OreFilterMode mode = Platform
                    .rotateEnum(getFilterMode(), Mouse.isButtonDown(1), Settings.ORE_FILTER_MODE.getPossibleValues());
            ((ContainerOreFilter) this.inventorySlots).setFilterMode(mode);

            try {
                NetworkHandler.instance.sendToServer(new PacketValueConfig("OreFilterMode", mode.name()));
            } catch (IOException e) {
                AELog.debug(e);
            }

            if (this.useNEIFilter) {
                NEI.searchField.updateFilter();
            }
        }
    }

    @Override
    public void initGui() {
        super.initGui();

        this.textField.x = this.guiLeft + 12;
        this.textField.y = this.guiTop + 35;
        this.textField.setFocused(true);

        this.modeButton = new GuiImgButton(
                this.guiLeft - 18,
                this.guiTop + 8,
                Settings.ORE_FILTER_MODE,
                getFilterMode());
        this.buttonList.add(this.modeButton);

        ((ContainerOreFilter) this.inventorySlots).setTextField(this.textField);
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();

        if (this.useNEIFilter) {
            this.useNEIFilter = false;
            NEI.searchField.updateFilter();
        }
    }

    public String getText() {
        return this.textField.getText();
    }

    public boolean useNEIFilter() {
        return this.useNEIFilter;
    }

    @Override
    public void drawFG(int offsetX, int offsetY, int mouseX, int mouseY) {
        this.modeButton.set(getFilterMode());

        this.fontRendererObj
                .drawString(GuiText.OreFilterLabel.getLocal(), 12, 8, ColorUtils.guiTextColorGray.getColor());

        String counterText = String.valueOf(textField.getText().length()) + "/"
                + String.valueOf(textField.getMaxStringLength());
        int counterColor = textField.getText().length() == textField.getMaxStringLength()
                ? ColorUtils.oreFilterTextLengthFull.getColor()
                : ColorUtils.guiTextColorGray.getColor();
        this.fontRendererObj
                .drawString(counterText, xSize - fontRendererObj.getStringWidth(counterText) - 13, 25, counterColor);

        int errorY = 49;
        for (String line : getErrorLines()) {
            this.fontRendererObj.drawString(line, 12, errorY, ColorUtils.oreFilterTextLengthFull.getColor());
            errorY += 10;
        }
    }

    /** The syntax error wrapped to the width of the text box. Checked again only when the text or the mode changed. */
    @SuppressWarnings("unchecked")
    private List<String> getErrorLines() {
        final String text = this.textField.getText();
        final OreFilterMode mode = getFilterMode();
        if (!text.equals(this.checkedText) || mode != this.checkedMode) {
            this.checkedText = text;
            this.checkedMode = mode;
            final String error = OreFilteredList.getSyntaxError(text, mode);
            this.errorLines = error == null ? Collections.emptyList()
                    : this.fontRendererObj.listFormattedStringToWidth(error, this.textField.w);
        }
        return this.errorLines;
    }

    @Override
    public void drawBG(int offsetX, int offsetY, int mouseX, int mouseY) {
        this.bindTexture("guis/renamer.png");
        // The panel is 61 rows: 57 down to below the error line, then a 4 row bottom edge. Each further error line
        // repeats the 10 plain rows above that edge.
        final int extraHeight = 10 * Math.max(0, getErrorLines().size() - 1);
        this.drawTexturedModalRect(offsetX, offsetY, 0, 0, this.xSize, 57);
        for (int y = 0; y < extraHeight; y += 10) {
            this.drawTexturedModalRect(offsetX, offsetY + 57 + y, 0, 47, this.xSize, 10);
        }
        this.drawTexturedModalRect(offsetX, offsetY + 57 + extraHeight, 0, 57, this.xSize, 4);
        this.textField.drawTextBox();

        if (this.useNEIFilter) {
            drawRect(textField.x - 1, textField.y - 1, textField.x + textField.w, textField.y, 0xFFFFFF00); // Top

            drawRect(
                    textField.x - 1,
                    textField.y + textField.h - 1,
                    textField.x + textField.w,
                    textField.y + textField.h,
                    0xFFFFFF00); // Bottom

            drawRect(textField.x - 1, textField.y, textField.x, textField.y + textField.h - 1, 0xFFFFFF00); // Left

            drawRect(
                    textField.x + textField.w - 1,
                    textField.y,
                    textField.x + textField.w,
                    textField.y + textField.h - 1,
                    0xFFFFFF00); // Right
        }
    }

    @Override
    protected void mouseClicked(final int xCoord, final int yCoord, final int btn) {

        if (btn == 0 && NEI.searchField.existsSearchField() && textField.isMouseIn(xCoord, yCoord)) {
            if (textField.isFocused() && (System.currentTimeMillis() - lastclicktime < 400)) { // double click
                useNEIFilter = !useNEIFilter;
                NEI.searchField.updateFilter();
            }
            lastclicktime = System.currentTimeMillis();
        }

        this.textField.mouseClicked(xCoord, yCoord, btn);
        super.mouseClicked(xCoord, yCoord, btn);
    }

    @Override
    protected void keyTyped(final char character, final int key) {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            try {
                NetworkHandler.instance.sendToServer(new PacketValueConfig("OreFilter", this.textField.getText()));
            } catch (IOException e) {
                AELog.debug(e);
            }

            NetworkHandler.instance.sendToServer(new PacketSwitchGuis());

        } else if (!this.textField.textboxKeyTyped(character, key)) {
            super.keyTyped(character, key);
        }
    }

    public boolean isOverTextField(final int mousex, final int mousey) {
        return textField.isMouseIn(mousex, mousey);
    }

    public void setTextFieldValue(final String displayName, final int mousex, final int mousey, final ItemStack stack) {
        final int[] ores = OreDictionary.getOreIDs(stack);

        if (ores.length > 0) {

            // left click
            if (Mouse.isButtonDown(0)) {
                // If had something in text field before
                // add a ` | ` automatically
                String oldText = textField.getText();
                if (!oldText.isEmpty()) {
                    oldText = oldText + " | ";
                }

                textField.setText(oldText + OreDictionary.getOreName(ores[0]));

            } else if (Mouse.isButtonDown(1)) {
                // right click
                textField.setText(OreDictionary.getOreName(ores[0]));
            }

            // Move the cursor to end
            textField.setCursorPositionEnd();
        }
    }
}
