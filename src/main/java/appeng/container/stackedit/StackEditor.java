package appeng.container.stackedit;

import java.util.function.IntFunction;

import org.jspecify.annotations.Nullable;

import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerStackAmount;
import appeng.container.sync.ActionHandler;
import appeng.container.sync.StreamCodecs;
import appeng.container.sync.SyncRegistrar;
import appeng.core.sync.GuiBridge;

public final class StackEditor {

    private final AEBaseContainer owner;
    private final IntFunction<@Nullable IStackEditTarget> targets;
    private final ActionHandler<Integer> request;

    /**
     * @param targets resolves a slot index to its target on the server, or {@code null} if the slot cannot be edited
     */
    public StackEditor(final AEBaseContainer owner, final SyncRegistrar sync, final String key,
            final IntFunction<@Nullable IStackEditTarget> targets) {
        this.owner = owner;
        this.targets = targets;
        this.request = sync.actionC2S(key, StreamCodecs.intValue()).onServerAction(this::open);
    }

    public void request(final int slot) {
        request.send(slot);
    }

    private void open(final int slot) {
        if (this.owner.getInventoryPlayer().getItemStack() != null) {
            return;
        }

        final IStackEditTarget target = this.targets.apply(slot);
        if (target == null || target.getStack() == null) return;
        if (!target.canEditAmount() && !target.canEditName()) return;

        if (owner.openSubGui(GuiBridge.GUI_STACK_AMOUNT) instanceof ContainerStackAmount editor) {
            editor.bind(target);
        }
    }
}
