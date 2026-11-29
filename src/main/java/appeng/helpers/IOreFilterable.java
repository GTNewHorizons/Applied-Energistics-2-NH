package appeng.helpers;

import appeng.api.config.OreFilterMode;

public interface IOreFilterable {

    /**
     * Get oredictionary filter
     */
    String getFilter();

    /**
     * Set oredictionary filter
     */
    void setFilter(String filter);

    /**
     * How the filter text is interpreted. A host that does not store a mode keeps the behaviour from before modes
     * existed.
     */
    default OreFilterMode getFilterMode() {
        return OreFilterMode.MIXED;
    }

    default void setFilterMode(OreFilterMode mode) {}
}
