package appeng.api.storage.data;

import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEKey;
import appeng.me.cache.ItemFlowGridCache.FlowRate;

/**
 * Used to display and filter items shown.
 */
public interface IDisplayRepo {

    /**
     * Set how many pin rows are currently visible (crafting and player). Only pins in these rows hide items from the
     * main inventory; pins in reduced/hidden rows show in the main list again.
     */
    default void setVisiblePinRows(int craftingRows, int playerRows) {}

    void setPins(List<AEKey> craftingPins, @Nullable AEKey[] playerPins);

    @Nullable
    IAEStack<?> getCraftingPin(int index);

    @Nullable
    IAEStack<?> getPlayerPin(int index);

    void postUpdate(final IAEStack<?> stack);

    void setViewCell(final ItemStack[] filters);

    IAEStack<?> getReferenceStack(int idx);

    ItemStack getItem(int idx);

    void updateView();

    int size();

    void clear();

    boolean hasPower();

    void setPowered(final boolean hasPower);

    int getRowSize();

    void setRowSize(final int rowSize);

    String getSearchString();

    void setSearchString(@NonNull final String searchString);

    boolean isPaused();

    void setPaused(boolean paused);

    FlowRate getFlowRate(AEKey what);

    void updateFlowRates(final Map<AEKey, FlowRate> rates);
}
