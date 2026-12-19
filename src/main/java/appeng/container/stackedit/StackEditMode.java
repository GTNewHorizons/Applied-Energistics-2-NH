package appeng.container.stackedit;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.core.sync.GuiBridge;

public enum StackEditMode {

    AMOUNT(GuiBridge.GUI_STACK_AMOUNT),
    NAME(GuiBridge.GUI_STACK_RENAME);

    private final GuiBridge gui;

    StackEditMode(final GuiBridge gui) {
        this.gui = gui;
    }

    public GuiBridge getGui() {
        return this.gui;
    }

    public boolean canEdit(final IAEStack<?> stack) {
        return this != NAME || stack instanceof IAEItemStack;
    }
}
