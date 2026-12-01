package appeng.items.contents;

import java.io.IOException;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import org.jspecify.annotations.Nullable;

import appeng.api.config.PinsRows;
import appeng.api.stacks.AEKey;
import appeng.core.AELog;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketPinsUpdate;

public class PinsHandler {

    private final PinsHolder holder;
    private PinList pinsInv;
    private PinsRows craftingPinsRows;
    private PinsRows playerPinsRows;
    private final EntityPlayer player;

    private @Nullable PinList sentPins;
    private int sentVersion;

    public PinsHandler(PinsHolder holder, EntityPlayer player) {
        this.holder = holder;
        this.pinsInv = this.holder.getPinsInv(player);
        this.player = player;
        this.craftingPinsRows = this.holder.getCraftingPinsRows(player);
        this.playerPinsRows = this.holder.getPlayerPinsRows(player);
    }

    public void setPin(int idx, @Nullable AEKey key) {
        final int craftLimit = craftingPinsRows.getSlotCount();

        // Block pin items
        if (idx < craftLimit) {
            if (key != null) {
                return;
            }
        }

        if (key != null) {
            for (int i = 0; i < pinsInv.size(); i++) {

                // Block swap items
                if (i < craftLimit) continue;

                if (key.equals(pinsInv.getPin(i))) {
                    pinsInv.setPin(i, pinsInv.getPin(idx));
                    break;
                }
            }
        }
        pinsInv.setPin(idx, key);
        holder.markDirty();
    }

    // Adds crafted items only to the crafting pin section (indices 0 to craftingRows*9-1).
    public void addCraftingPin(AEKey key) {
        int maxCraftingSlots = craftingPinsRows.getSlotCount();
        if (maxCraftingSlots <= 0) return;

        // Stop at first empty slot or duplicate, avoid needless shifting.
        int shiftLimit = -1;
        for (int i = 0; i < maxCraftingSlots; i++) {
            final AEKey current = pinsInv.getPin(i);
            if (current == null || current.equals(key)) {
                shiftLimit = i;
                break;
            }
        }

        // No duplicate and no empty slot found -> section is full, drop the oldest entry.
        if (shiftLimit < 0) {
            shiftLimit = maxCraftingSlots - 1;
        }

        for (int i = shiftLimit; i > 0; i--) {
            pinsInv.setPin(i, pinsInv.getPin(i - 1));
        }
        pinsInv.setPin(0, key);

        holder.markDirty();
    }

    public void setPinsRows(PinsRows craftingRows, PinsRows playerRows) {
        if (craftingPinsRows == craftingRows && playerPinsRows == playerRows) return;
        final int oldCraftLimit = craftingPinsRows.getSlotCount();
        final int newCraftLimit = craftingRows.getSlotCount();
        if (newCraftLimit < oldCraftLimit) {
            for (int i = newCraftLimit; i < oldCraftLimit; i++) {
                // Clean new row before add
                pinsInv.setPin(i, null);
            }
        }
        craftingPinsRows = craftingRows;
        playerPinsRows = playerRows;
        holder.setPinsRows(player, craftingRows, playerRows);
    }

    public PinsRows getCraftingPinsRows() {
        return craftingPinsRows;
    }

    public PinsRows getPlayerPinsRows() {
        return playerPinsRows;
    }

    public void writeToNBT(NBTTagCompound data) {
        final NBTTagCompound pinsData = new NBTTagCompound();
        holder.writeToNBT(pinsData, "pins");
        final NBTTagList pins = pinsData.getTagList("pins", NBT.TAG_COMPOUND);
        for (int i = 0; i < pins.tagCount(); i++) {
            final NBTTagCompound playerPins = pins.getCompoundTagAt(i);
            if (player.getPersistentID().toString().equals(playerPins.getString("playerId"))) {
                data.setTag("pins", playerPins);
                break;
            }
        }
    }

    public void readFromNBT(NBTTagCompound data) {
        final NBTTagCompound playerPins = (NBTTagCompound) data.getCompoundTag("pins").copy();
        playerPins.setString("playerId", player.getPersistentID().toString());
        final NBTTagList pins = new NBTTagList();
        pins.appendTag(playerPins);
        final NBTTagCompound pinsData = new NBTTagCompound();
        pinsData.setTag("pins", pins);
        holder.readFromNBT(pinsData, "pins");
        pinsInv = holder.getPinsInv(player);
        craftingPinsRows = holder.getCraftingPinsRows(player);
        playerPinsRows = holder.getPlayerPinsRows(player);
        holder.markDirty();
    }

    public EntityPlayer getPlayer() {
        return player;
    }

    public void update(boolean forceSendPacket) {
        if (!forceSendPacket && pinsInv == sentPins && pinsInv.getVersion() == sentVersion) return;
        sentPins = pinsInv;
        sentVersion = pinsInv.getVersion();

        final AEKey[] pins = new AEKey[PinList.TOTAL_SLOTS];
        for (int i = 0; i < PinList.TOTAL_SLOTS; i++) {
            pins[i] = pinsInv.getPin(i);
        }

        if (player instanceof EntityPlayerMP mp) {
            try {
                NetworkHandler.instance.sendTo(new PacketPinsUpdate(pins, craftingPinsRows, playerPinsRows), mp);
            } catch (IOException e) {
                AELog.debug(e);
            }
        }
    }
}
