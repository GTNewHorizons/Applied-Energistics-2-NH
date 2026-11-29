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
