package appeng.container.implementations;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.container.ContainerSubGui;
import appeng.container.PrimaryGui;
import appeng.container.stackedit.IStackEditTarget;
import appeng.container.sync.ActionHandler;
import appeng.container.sync.StreamCodecs;
import appeng.container.sync.SyncCodecs;
import appeng.container.sync.handlers.BooleanSyncHandler;
import appeng.container.sync.handlers.ObjectSyncHandler;
import appeng.util.item.AEItemStack;

@NullMarked
public class ContainerStackAmount extends ContainerSubGui {

    private record Edit(long amount, @Nullable String name) {}

    private final ActionHandler<Edit> editAction;
    private final BooleanSyncHandler canEditName;
    private final BooleanSyncHandler canEditAmount;

    private final ObjectSyncHandler<@Nullable IAEStack<?>> stack;
    private @Nullable IStackEditTarget target;
    private @Nullable Runnable stackListener;

    public ContainerStackAmount(final InventoryPlayer ip, final Object anchor) {
        super(ip, anchor);
        this.editAction = syncRegistrar().actionC2S("edit", StreamCodecs.<Edit>of(Edit.class.getName(), (buf, edit) -> {
            buf.writeLong(edit.amount());
            buf.writeBoolean(edit.name() != null);
            if (edit.name() != null) StreamCodecs.string().write(buf, edit.name());
        }, buf -> new Edit(buf.readLong(), buf.readBoolean() ? StreamCodecs.string().read(buf) : null)))
                .onServerAction(this::applyEdit);
        this.canEditAmount = syncRegistrar().booleanS2C("canEditAmount");
        this.canEditName = syncRegistrar().booleanS2C("canEditName");
        this.stack = this.syncRegistrar().objectS2C("stack", SyncCodecs.aeStack(), null)
                .onClientChange((oldValue, newValue) -> {
                    if (this.stackListener != null) {
                        this.stackListener.run();
                    }
                });
    }

    public void bind(final IStackEditTarget target) {
        this.target = target;
        final IAEStack<?> current = target.getStack();
        canEditAmount.set(target.canEditAmount());
        canEditName.set(target.canEditName());
        this.stack.set(current == null ? null : current.copy());
        // Opening the GUI already sent the initial sync without the stack, so send it now instead of next tick.
        this.getSyncManager().flushSync();
    }

    public @Nullable IAEStack<?> getStack() {
        return this.stack.get();
    }

    public void setStackListener(final @Nullable Runnable listener) {
        this.stackListener = listener;
    }

    public boolean canEditAmount() {
        return canEditAmount.get();
    }

    public boolean canEditName() {
        return canEditName.get();
    }

    public void submit(long amount, @Nullable String name) {
        editAction.send(new Edit(amount, name));
    }

    private void applyEdit(Edit edit) {
        final IStackEditTarget target = this.target;
        final IAEStack<?> shown = getStack();
        final IAEStack<?> current = target == null ? null : target.getStack();
        if (target != null && shown != null && current != null && current.isSameType(shown) && edit.amount() > 0) {
            IAEStack<?> result = current.copy();
            if (edit.name() != null && canEditName() && current instanceof IAEItemStack item) {
                ItemStack stack = item.getItemStack();
                if (edit.name().isBlank()) {
                    stack.func_135074_t();
                } else {
                    stack.setStackDisplayName(edit.name());
                }
                result = AEItemStack.create(stack);
            }
            long amount = canEditAmount() && edit.amount() != shown.getStackSize() ? edit.amount()
                    : current.getStackSize();
            target.setStack(result.setStackSize(amount));
        }

        final PrimaryGui primaryGui = this.getPrimaryGui();
        if (primaryGui != null) {
            primaryGui.open(this.getInventoryPlayer().player);
        }
    }
}
