package appeng.api.storage;

import org.jspecify.annotations.NullMarked;

import appeng.api.stacks.AEKey;

@NullMarked
@FunctionalInterface
public interface AmountVisitor {

    /**
     * @return false to stop the enumeration
     */
    boolean visit(AEKey key, long amount);
}
