package appeng.api.implementations.tiles;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import appeng.api.networking.crafting.ICraftingPatternDetails;

/** Optional batch capacity for an {@link ICraftingMachine}. */
public interface IPatternProviderBatchTarget {

    /**
     * Return the capacity of the receiving face without reserving space or modifying {@code table}. The table is null
     * during scheduling and contains all inputs for {@code maxMultiplier} executions before a push. Zero rejects the
     * push. A smaller positive capacity allows a retry.
     */
    default int getMaxPatternPushMultiplier(ICraftingPatternDetails patternDetails, @Nullable InventoryCrafting table,
            int maxMultiplier, ForgeDirection ejectionDirection) {
        return maxMultiplier > 0 ? 1 : 0;
    }
}
