package appeng.api.config;

public enum AdvancedBlockingMode {
    /**
     * Use the old blocking mode logic (ignore circuits, etc.)
     */
    DEFAULT,

    /**
     * Block on customized ignore list.
     */
    CUSTOM
}
