package appeng.api.networking.storage;

import org.jspecify.annotations.NullMarked;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyTypeFilter;

/**
 * Watches one amount. Each watch method replaces the previous subscription and returns the current amount.
 */
@NullMarked
public interface IStorageAmountWatcher {

    long watchExactAmount(AEKey key);

    long watchFuzzyAmount(AEKey key, FuzzyMode mode);

    long watchTypeAmount(AEKeyTypeFilter types);

    void clear();
}
