package appeng.crafting;

import appeng.api.networking.crafting.ICraftingMedium;
import appeng.api.networking.crafting.ICraftingMedium.BlockingMode;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.container.ContainerNull;
import appeng.util.inv.MEInventoryCrafting;

public final class PatternPush extends MEInventoryCrafting {

    public final int multiplier;
    public int retryMultiplier;

    public PatternPush(boolean craftable, int slots, int multiplier) {
        super(new ContainerNull(), craftable ? 3 : slots, craftable ? 3 : 1);
        this.multiplier = multiplier;
    }

    public static int getMaxMultiplier(ICraftingMedium medium, ICraftingPatternDetails pattern, int limit) {
        if (!medium.canMergePatternPush(pattern)) return 1;
        if (medium.getBlockingMode() == BlockingMode.BLOCKING) limit = 1;
        return Math.max(0, Math.min(limit, medium.getMaxPatternPushMultiplier(pattern, limit)));
    }

    public static int limitByOutputSpace(ICraftingPatternDetails pattern, IItemList<IAEStack<?>> waiting, int limit) {
        for (final IAEStack<?> output : pattern.getCondensedAEOutputs()) {
            if (output.getStackSize() <= 0) continue;
            final IAEStack<?> pending = waiting.findPrecise(output);
            final long space = Long.MAX_VALUE - (pending == null ? 0 : pending.getStackSize());
            limit = (int) Math.min(limit, space / output.getStackSize());
        }
        return limit;
    }
}
