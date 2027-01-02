package appeng.container.implementations;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEKey;

/**
 * One terminal row. {@code what} is null when the client already knows the key of {@code serial}. An entry that is
 * neither stored nor craftable removes the row and frees its serial.
 */
@NullMarked
public record TerminalInventoryEntry(long serial, @Nullable AEKey what, long storedAmount, boolean craftable) {

    public boolean isRemoval() {
        return this.storedAmount <= 0 && !this.craftable;
    }
}
