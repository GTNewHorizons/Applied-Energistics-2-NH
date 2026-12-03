package appeng.api.storage;

import java.util.Objects;
import java.util.function.Predicate;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.AEKey;

@NullMarked
public final class StorageCandidateQuery {

    private final @Nullable AEKey fuzzyKey;
    private final @Nullable FuzzyMode fuzzyMode;
    private final Predicate<AEKey> filter;

    private StorageCandidateQuery(@Nullable AEKey fuzzyKey, @Nullable FuzzyMode fuzzyMode, Predicate<AEKey> filter) {
        this.fuzzyKey = fuzzyKey;
        this.fuzzyMode = fuzzyMode;
        this.filter = filter;
    }

    public static StorageCandidateQuery filter(Predicate<AEKey> filter) {
        return new StorageCandidateQuery(null, null, Objects.requireNonNull(filter));
    }

    public static StorageCandidateQuery fuzzy(AEKey key, FuzzyMode mode) {
        return new StorageCandidateQuery(Objects.requireNonNull(key), Objects.requireNonNull(mode), candidate -> true);
    }

    public @Nullable AEKey fuzzyKey() {
        return this.fuzzyKey;
    }

    public @Nullable FuzzyMode fuzzyMode() {
        return this.fuzzyMode;
    }

    public boolean matches(AEKey key) {
        return this.filter.test(key);
    }
}
