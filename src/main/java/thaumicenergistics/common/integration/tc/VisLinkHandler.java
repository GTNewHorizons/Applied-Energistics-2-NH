package thaumicenergistics.common.integration.tc;

import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.core.localization.GuiText;
import appeng.util.Platform;

public final class VisLinkHandler {

    private VisLinkHandler() {}

    /** Loads or clears a consumer link without requiring the source to be online. */
    public static boolean applyCard(EntityPlayer player, IMemoryCard card, ItemStack stack, DigiVisSourceData link) {
        return applyCard(player, card, stack, link, true, candidate -> true);
    }

    /** Returns true when the server accepts a new link or clears the current one. */
    public static boolean applyCard(EntityPlayer player, IMemoryCard card, ItemStack stack, DigiVisSourceData link,
            boolean canClear, Predicate<DigiVisSourceData> validator) {
        if (Platform.isClient()) return false;

        String name = card.getSettingsName(stack);
        if (GuiText.Blank.getUnlocalized().equals(name)) {
            if (!canClear) return false;
            link.clearData();
            card.notifyUser(player, MemoryCardMessages.SETTINGS_CLEARED);
            return true;
        }

        if (!DigiVisSourceData.SOURCE_UNLOC_NAME.equals(name)) return false;

        boolean accepted = link.tryLink(card.getData(stack), validator);
        card.notifyUser(player, accepted ? MemoryCardMessages.SETTINGS_LOADED : MemoryCardMessages.INVALID_MACHINE);
        return accepted;
    }
}
