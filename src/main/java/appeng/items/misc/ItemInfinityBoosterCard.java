package appeng.items.misc;

import java.util.EnumSet;

import appeng.core.features.AEFeature;
import appeng.items.AEBaseItem;

public class ItemInfinityBoosterCard extends AEBaseItem {

    public ItemInfinityBoosterCard() {
        setFeature(EnumSet.of(AEFeature.WirelessAccessTerminal));
        setMaxStackSize(1);
    }
}
