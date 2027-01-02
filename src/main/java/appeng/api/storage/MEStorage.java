package appeng.api.storage;

import net.minecraft.util.IChatComponent;

import org.jspecify.annotations.NullMarked;

import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.stacks.AEKey;

/**
 * AE's Equivalent to IInventory, used to reading contents, and manipulating contents of ME Inventories.
 * <p>
 * Implementations should COMPLETELY ignore stack size limits from an external view point, and return 0 for keys they do
 * not handle.
 */
@NullMarked
public interface MEStorage {

    long getAmount(AEKey what);

    /**
     * Emits each key with a positive amount once. The visitor must not modify this storage or anything it is connected
     * to.
     */
    void visitAmounts(AmountVisitor visitor);

    default void forEachAmount(AmountConsumer consumer) {
        this.visitAmounts((key, amount) -> {
            consumer.accept(key, amount);
            return true;
        });
    }

    /**
     * Store new items, or simulate the addition of new items into the ME Inventory.
     *
     * @param what   what to insert
     * @param amount how much of it to insert. must not be negative
     * @param mode   action type
     * @return returns the number of items inserted.
     */
    long insert(AEKey what, long amount, Actionable mode, BaseActionSource source);

    /**
     * Extract the specified item from the ME Inventory
     *
     * @param what   what to extract
     * @param amount how much of it to extract (at most)
     * @param mode   simulate, or perform action?
     * @return returns the number of items extracted
     */
    long extract(AEKey what, long amount, Actionable mode, BaseActionSource source);

    IChatComponent getDescription();
}
