/*
 * The MIT License (MIT) Copyright (c) 2013 AlgorithmX2 Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software
 * without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute,
 * sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions: The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE
 * AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package appeng.api.networking.crafting;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;

import appeng.util.ScheduledReason;
import appeng.util.inv.MEInventoryCrafting;

/**
 * A place to send Items for crafting purposes, this is considered part of AE's External crafting system.
 */
public interface ICraftingMedium {

    /**
     * instruct a medium to create the item represented by the pattern+details, the items on the table, and where if
     * possible the output should be directed.
     *
     * @param patternDetails details
     * @param table          crafting table
     * @return if the pattern was successfully pushed.
     */
    boolean pushPattern(ICraftingPatternDetails patternDetails, InventoryCrafting table);

    /** Whether this medium can accept multiple executions of this pattern in one push. */
    default boolean canMergePatternPush(ICraftingPatternDetails patternDetails) {
        return false;
    }

    /**
     * Returns a capacity up to {@code maxMultiplier} without reserving it. Zero blocks even a single execution.
     */
    default int getMaxPatternPushMultiplier(ICraftingPatternDetails patternDetails, int maxMultiplier) {
        return maxMultiplier > 0 ? 1 : 0;
    }

    /**
     * {@link MEInventoryCrafting#getAEStackInSlot(int)} includes the full item or fluid amount for all
     * {@code multiplier} executions. Accept all or return false without changing the table or destination.
     */
    default boolean pushPattern(ICraftingPatternDetails patternDetails, MEInventoryCrafting table, int multiplier) {
        return multiplier == 1 && pushPattern(patternDetails, table);
    }

    /**
     * @return if this is false, the crafting engine will refuse to send new jobs to this medium.
     */
    boolean isBusy();

    /**
     * @return An itemstack representing the machine that will craft the patterns pushed into this medium. Shown in the
     *         crafting simulation tree view.
     */
    default ItemStack getCrafterIcon() {
        return null;
    }

    /**
     * @return The blocking mode of the crafting medium.
     */
    default BlockingMode getBlockingMode() {
        return BlockingMode.NONE;
    }

    /**
     * @return true if this medium completes the crafting job immediately on push without returning crafted outputs.
     */
    default boolean isFakeCraftingMode() {
        return false;
    }

    default ScheduledReason getScheduledReason() {
        return ScheduledReason.UNDEFINED;
    }

    enum BlockingMode {
        NONE,
        BLOCKING,
        SMART_BLOCKING
    }
}
