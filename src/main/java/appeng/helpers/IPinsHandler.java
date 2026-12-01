package appeng.helpers;

import org.jspecify.annotations.Nullable;

import appeng.api.config.PinsRows;
import appeng.api.stacks.AEKey;
import appeng.api.storage.data.IAEStack;
import appeng.items.contents.PinList;

public interface IPinsHandler {

    default int getPinCount() {
        return PinList.TOTAL_SLOTS;
    }

    default void setPin(@Nullable AEKey key, int idx) {
        throw new UnsupportedOperationException("setPin is not supported by this handler");
    }

    default void setAEPins(@Nullable AEKey[] pins) {
        throw new UnsupportedOperationException("setAEPins is not supported by this handler");
    }

    default IAEStack<?> getAEPin(int idx) {
        throw new UnsupportedOperationException("getAEPin is not supported by this handler");
    }

    default PinsRows getCraftingPinsRows() {
        return PinsRows.DISABLED;
    }

    default PinsRows getPlayerPinsRows() {
        return PinsRows.DISABLED;
    }

    default void setPinsRows(PinsRows craftingRows, PinsRows playerRows) {
        throw new UnsupportedOperationException("setPlayerPinsRows is not supported by this handler");
    }
}
