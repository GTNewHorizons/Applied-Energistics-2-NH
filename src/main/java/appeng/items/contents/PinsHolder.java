package appeng.items.contents;

import java.util.HashMap;
import java.util.Map.Entry;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.config.PinsRows;
import appeng.api.config.PinsState;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.ITerminalPins;
import appeng.tile.inventory.IAEAppEngInventory;
import appeng.tile.inventory.InvOperation;

public class PinsHolder implements IAEAppEngInventory {

    private final ItemStack holder;

    private final HashMap<UUID, PinList> pinsMap = new HashMap<>();
    private final HashMap<UUID, PinsRows> craftingPinsRowsMap = new HashMap<>();
    private final HashMap<UUID, PinsRows> playerPinsRowsMap = new HashMap<>();

    private boolean initialized = false;

    public PinsHolder(final ItemStack holder) {
        this.holder = holder;
        this.readFromNBT(holder.getTagCompound(), "pins");
        this.initialized = true;
    }

    public PinsHolder(final ITerminalPins terminalPart) {
        holder = null;
        this.initialized = true;
    }

    public void writeToNBT(@NonNull ItemStack stack, String name) {
        if (!stack.hasTagCompound()) {
            stack.setTagCompound(new NBTTagCompound());
        }
        this.writeToNBT(stack.getTagCompound(), name);
        if (stack.getTagCompound().hasNoTags()) {
            stack.setTagCompound(null);
        }
    }

    public void writeToNBT(final NBTTagCompound data, final String name) {
        final NBTTagList c = new NBTTagList();

        for (Entry<UUID, PinList> entry : this.pinsMap.entrySet()) {
            final UUID playerId = entry.getKey();
            final PinList pins = entry.getValue();

            final NBTTagCompound itemList = new NBTTagCompound();
            itemList.setString("playerId", playerId.toString());
            PinsRows cr = craftingPinsRowsMap.get(playerId);
            PinsRows pr = playerPinsRowsMap.get(playerId);
            itemList.setInteger("craftingPinsRows", cr != null ? cr.ordinal() : 0);
            itemList.setInteger("playerPinsRows", pr != null ? pr.ordinal() : 0);
            for (int x = 0; x < pins.size(); x++) {
                final AEKey pin = pins.getPin(x);
                if (pin != null) {
                    itemList.setTag("#" + x, pin.toNBT());
                }
            }
            c.appendTag(itemList);
        }

        if (c.tagCount() == 0) {
            data.removeTag(name);
        } else {
            data.setTag(name, c);
        }
    }

    public void readFromNBT(@Nullable final NBTTagCompound data, final String name) {
        if (data == null || !data.hasKey(name, NBT.TAG_LIST)) {
            return;
        }
        final NBTTagList list = data.getTagList(name, NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            final NBTTagCompound itemList = list.getCompoundTagAt(i);
            final String playerIdStr = itemList.getString("playerId");
            final UUID playerId = UUID.fromString(playerIdStr);

            final PinList pins = new PinList();

            final boolean hasNewFormat = itemList.hasKey("craftingPinsRows");
            int craftingOrdinal = hasNewFormat ? itemList.getInteger("craftingPinsRows") : 0;
            final int playerOrdinal;
            if (hasNewFormat) {
                playerOrdinal = Math.min(itemList.getInteger("playerPinsRows"), PinsRows.values().length - 1);
            } else {
                final int oldState = itemList.getInteger("pinsState");
                playerOrdinal = Math.min(Math.max(oldState, 0), PinsState.values().length - 1);
                for (int x = 0; x < 36; x++) {
                    final String key = "#" + x;
                    if (itemList.hasKey(key)) {
                        pins.setPin(PinList.PLAYER_OFFSET + x, readPin(itemList.getCompoundTag(key)));
                    }
                }
            }

            if (!hasNewFormat) {
                craftingOrdinal = Math.min(craftingOrdinal, PinsRows.values().length - 1);
            }

            for (int x = 0; x < pins.size(); x++) {
                final String key = "#" + x;
                if (hasNewFormat && itemList.hasKey(key)) {
                    pins.setPin(x, readPin(itemList.getCompoundTag(key)));
                }
            }

            this.pinsMap.put(playerId, pins);
            this.craftingPinsRowsMap
                    .put(playerId, PinsRows.fromOrdinal(Math.min(craftingOrdinal, PinsRows.values().length - 1)));
            this.playerPinsRowsMap
                    .put(playerId, PinsRows.fromOrdinal(Math.min(playerOrdinal, PinsRows.values().length - 1)));
        }
    }

    private static @Nullable AEKey readPin(NBTTagCompound tag) {
        if (tag.hasKey(AEKey.TYPE_FIELD, NBT.TAG_STRING)) {
            return AEKey.fromNBT(tag);
        }
        return AEItemKey.of(ItemStack.loadItemStackFromNBT(tag));
    }

    public PinList getPinsInv(EntityPlayer player) {
        return this.pinsMap.computeIfAbsent(player.getPersistentID(), k -> new PinList());
    }

    public PinsRows getCraftingPinsRows(EntityPlayer player) {
        return this.craftingPinsRowsMap.computeIfAbsent(player.getPersistentID(), k -> PinsRows.DISABLED);
    }

    public void setPinsRows(EntityPlayer player, PinsRows craftingRows, PinsRows playerRows) {
        this.craftingPinsRowsMap.put(player.getPersistentID(), craftingRows);
        this.playerPinsRowsMap.put(player.getPersistentID(), playerRows);
        markDirty();
    }

    public PinsRows getPlayerPinsRows(EntityPlayer player) {
        return this.playerPinsRowsMap.computeIfAbsent(player.getPersistentID(), k -> PinsRows.DISABLED);
    }

    public void markDirty() {
        if (holder == null || !initialized) return;
        this.writeToNBT(holder, "pins");
    }

    @Override
    public void saveChanges() {
        markDirty();
    }

    @Override
    public void onChangeInventory(IInventory inv, int slot, InvOperation mc, ItemStack removedStack,
            ItemStack newStack) {
        markDirty();
    }

    public PinsHandler getHandler(EntityPlayer player) {
        return new PinsHandler(this, player);
    }
}
