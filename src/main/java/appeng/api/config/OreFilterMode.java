package appeng.api.config;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * How the text of an ore dictionary filter is interpreted.
 */
public enum OreFilterMode {

    /**
     * Only {@code !}, {@code &}, {@code |}, {@code *} and round brackets for grouping. No regex features.
     */
    SIMPLE,

    /**
     * The whole text is one Java regular expression.
     */
    REGEX,

    /**
     * The behaviour from before modes existed: the simplified syntax without grouping, read left to right, which turns
     * into a regex as soon as the text contains one of {@code \ ^ $ + ( ) [ ]}.
     */
    MIXED;

    /**
     * Picks the mode for a filter loaded from storage.
     *
     * @param storedName the saved mode name, or null / empty if none was saved
     * @param filter     the filter text saved next to it
     * @return the saved mode; without one, {@link #MIXED} for a filter that already has text, since it was written
     *         before modes existed, and {@link #SIMPLE} for an empty one
     */
    @NonNull
    public static OreFilterMode resolve(@Nullable String storedName, @Nullable String filter) {
        if (storedName != null && !storedName.isEmpty()) {
            try {
                return OreFilterMode.valueOf(storedName);
            } catch (IllegalArgumentException ignored) {}
        }
        return filter == null || filter.isEmpty() ? SIMPLE : MIXED;
    }
}
