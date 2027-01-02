package appeng.client.gui.slots;

import static appeng.client.gui.implementations.GuiMEMonitorable.keyBindPickBlockAction;

import net.minecraft.item.ItemStack;

import org.jspecify.annotations.Nullable;

import appeng.api.storage.data.IAEStack;
import appeng.container.stackedit.StackEditMode;
import appeng.container.stackedit.StackEditor;
import appeng.container.sync.handlers.AEStackInventorySyncHandler;

public class VirtualMEPatternSlot extends VirtualMEPhantomSlot {

    private final StackEditor editor;

    public VirtualMEPatternSlot(int x, int y, AEStackInventorySyncHandler syncHandler, StackEditor editor,
            int slotIndex, TypeAcceptPredicate acceptType) {
        super(x, y, syncHandler, slotIndex, acceptType);
        this.editor = editor;
        this.showAmount = true;
    }

    @Override
    public void handleMouseClicked(@Nullable ItemStack itemStack, boolean isExtraAction, int mouseButton) {
        final IAEStack<?> stack = this.getAEStack();
        final StackEditMode mode = isExtraAction ? StackEditMode.NAME : StackEditMode.AMOUNT;
        if (mouseButton == keyBindPickBlockAction && itemStack == null
                && stack != null
                && mode.canEdit(stack)
                && (mode != StackEditMode.AMOUNT || this.showAmount)) {
            this.editor.request(mode, this.getSlotIndex());
            return;
        }

        super.handleMouseClicked(itemStack, isExtraAction, mouseButton);
    }
}
