package appeng.items.contents;

import java.util.Objects;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEKey;

@NullMarked
public class PinList {

    // Crafting pin slots: 0 to CRAFTING_SLOTS-1. Player pin slots: PLAYER_OFFSET to PLAYER_OFFSET+PLAYER_SLOTS-1.
    public static final int CRAFTING_SLOTS = 16 * 9;
    public static final int PLAYER_OFFSET = CRAFTING_SLOTS;
    public static final int PLAYER_SLOTS = 16 * 9;
    public static final int TOTAL_SLOTS = CRAFTING_SLOTS + PLAYER_SLOTS;

    private final @Nullable AEKey[] pins = new AEKey[TOTAL_SLOTS];
    private int version;

    public int size() {
        return this.pins.length;
    }

    public @Nullable AEKey getPin(int index) {
        return pins[index];
    }

    public void setPin(int index, @Nullable AEKey pin) {
        if (!Objects.equals(this.pins[index], pin)) {
            this.pins[index] = pin;
            this.version++;
        }
    }

    public int getVersion() {
        return this.version;
    }
}
