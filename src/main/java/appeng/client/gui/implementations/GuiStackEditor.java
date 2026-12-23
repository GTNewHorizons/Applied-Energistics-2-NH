package appeng.client.gui.implementations;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import appeng.api.storage.data.IAEStack;
import appeng.client.gui.slots.VirtualMESlotSingle;
import appeng.client.gui.widgets.IDropToFillTextField;
import appeng.client.gui.widgets.MEGuiTextField;
import appeng.container.implementations.ContainerStackEditor;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;
import appeng.helpers.Reflected;

public class GuiStackEditor extends GuiAmount implements IDropToFillTextField {

    private enum Layout {

        AMOUNT(107, 34, 0, 0),
        NAME(81, 11, 8, 27),
        AMOUNT_AND_NAME(144, 34, 106, 120);

        final int height;
        final int slotX;
        final int nameLabelY;
        final int nameFieldY;

        Layout(int height, int slotX, int nameLabelY, int nameFieldY) {
            this.height = height;
            this.slotX = slotX;
            this.nameLabelY = nameLabelY;
            this.nameFieldY = nameFieldY;
        }

        static Layout forEditor(ContainerStackEditor editor) {
            if (!editor.canEditName()) return AMOUNT;
            return editor.canEditAmount() ? AMOUNT_AND_NAME : NAME;
        }

        boolean hasAmount() {
            return this != NAME;
        }

        boolean hasName() {
            return this != AMOUNT;
        }
    }

    private Layout layout = Layout.AMOUNT;
    private String initialAmount = "";
    private final ContainerStackEditor container;
    private final VirtualMESlotSingle slot;
    private final MEGuiTextField nameField = new MEGuiTextField(156, 12);

    @Reflected
    public GuiStackEditor(final InventoryPlayer inventoryPlayer, final Object te) {
        super(new ContainerStackEditor(inventoryPlayer, te));
        this.container = (ContainerStackEditor) this.inventorySlots;

        nameField.setUnfocusWithEnter(false);
        this.slot = new VirtualMESlotSingle(34, 53, 0, null);
        this.container.setStackListener(this::update);
    }

    @Override
    protected int getAmountMaxLength() {
        return 19;
    }

    @Override
    protected boolean isAmountTextFieldVisible() {
        return layout.hasAmount();
    }

    @Override
    public void initGui() {
        ySize = layout.height;
        super.initGui();
        nextBtn.displayString = GuiText.Set.getLocal();
        if (!layout.hasAmount()) removeAmountButtons();
        nameField.x = guiLeft + 10;
        nameField.y = guiTop + layout.nameFieldY;
        slot.setX(layout.slotX);
        registerVirtualSlots(slot);
        focusField(layout.hasAmount() ? amountTextField : nameField);
    }

    @Override
    public void drawFG(final int offsetX, final int offsetY, final int mouseX, final int mouseY) {
        int color = ColorUtils.guiTextColorGray.getColor();
        if (layout.hasAmount()) {
            fontRendererObj.drawString(GuiText.SelectAmount.getLocal(), 8, 6, color);
        }
        if (layout.hasName()) {
            fontRendererObj.drawString(ButtonToolTips.ItemName.getLocal(), 10, layout.nameLabelY, color);
        }
    }

    @Override
    public void drawBG(int x, int y, int mouseX, int mouseY) {
        if (layout.hasAmount()) {
            drawAmountBackground(x, y, mouseX, mouseY);
        } else {
            drawNameOnlyBackground(x, y);
        }
        if (layout.hasName()) drawNameField();
        if (layout.hasAmount()) amountTextField.drawTextBox();
        nextBtn.enabled = getEditedAmount() > 0;
    }

    private void drawAmountBackground(int x, int y, int mouseX, int mouseY) {
        super.drawBG(x, y, mouseX, mouseY);
        if (layout == Layout.AMOUNT_AND_NAME) {
            bindTexture(getBackground());
            drawTexturedModalRect(x, y + 99, 0, 72, xSize, 22);
            drawTexturedModalRect(x, y + 121, 0, 84, xSize, 23);
        }
    }

    private void drawNameOnlyBackground(int x, int y) {
        bindTexture(getBackground());
        drawTexturedModalRect(x, y, 0, 0, xSize, 46);
        drawTexturedModalRect(x, y + 46, 0, 72, xSize, 35);
        drawTexturedModalRect(x + 10, y + 52, 33, 52, 18, 18);
    }

    private void drawNameField() {
        bindTexture(getBackground());
        drawTexturedModalRect(nameField.x, nameField.y, 60, 55, 52, 12);
        drawTexturedModalRect(nameField.x + 52, nameField.y, 61, 55, 52, 12);
        drawTexturedModalRect(nameField.x + 104, nameField.y, 69, 55, 52, 12);
        nameField.drawTextBox();
    }

    private long getEditedAmount() {
        IAEStack<?> stack = slot.getAEStack();
        if (stack == null) return 0;
        if (!layout.hasAmount() || amountTextField.getText().equals(initialAmount)) return stack.getStackSize();
        return getAmountLong();
    }

    @Override
    protected void actionPerformed(final GuiButton btn) {
        super.actionPerformed(btn);

        if (btn != nextBtn || !btn.enabled || slot.getAEStack() == null) return;

        long amount = getEditedAmount();
        if (amount <= 0) return;
        String name = nameField.getText();
        boolean rename = layout.hasName() && !name.equals(slot.getAEStack().getDisplayName());
        container.submit(amount, rename ? name : null);
    }

    private void focusField(MEGuiTextField field) {
        MEGuiTextField other = field == amountTextField ? nameField : amountTextField;
        other.setFocused(false);
        other.setCursorPositionEnd();
        field.setFocused(true);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (isOverTextField(x, y)) {
            focusField(nameField);
            nameField.mouseClicked(x, y, button);
            return;
        }
        if (layout.hasAmount() && amountTextField.isMouseIn(x, y)) focusField(amountTextField);
        super.mouseClicked(x, y, button);
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (layout == Layout.AMOUNT_AND_NAME && key == Keyboard.KEY_TAB) {
            MEGuiTextField next = nameField.isFocused() ? amountTextField : nameField;
            focusField(next);
            next.selectAll();
        } else if (!nameField.textboxKeyTyped(character, key)) {
            super.keyTyped(character, key);
        }
    }

    @Override
    public boolean isOverTextField(int x, int y) {
        return layout.hasName() && nameField.isMouseIn(x, y);
    }

    @Override
    public void setTextFieldValue(String displayName, int x, int y, ItemStack stack) {
        nameField.setText(displayName);
    }

    @Override
    protected String getBackground() {
        return "guis/craftAmt.png";
    }

    private void update() {
        IAEStack<?> stack = container.getStack();
        slot.setAEStack(stack);
        if (stack == null) return;

        Layout nextLayout = Layout.forEditor(container);
        if (layout != nextLayout) {
            layout = nextLayout;
            setWorldAndResolution(mc, width, height);
        }
        if (layout.hasName()) nameField.setText(stack.getDisplayName());
        if (layout.hasAmount()) {
            initialAmount = Long.toString(stack.getStackSize());
            amountTextField.setText(initialAmount);
        }
        MEGuiTextField initial = layout.hasAmount() ? amountTextField : nameField;
        focusField(initial);
        initial.selectAll();
    }
}
