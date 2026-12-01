package appeng.api.networking.storage;

import org.jspecify.annotations.NullMarked;

@NullMarked
public interface IStorageAmountWatcherHost {

    /**
     * Called with the watcher for the current network whenever the host changes networks. The previous watcher has
     * already been cleared.
     */
    void updateWatcher(IStorageAmountWatcher newWatcher);

    void onAmountChange(long amount);
}
