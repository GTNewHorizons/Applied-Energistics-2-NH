package appeng.items.contents;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLists;

@NullMarked
public final class TerminalPins {

    public static final int MAX_ROWS = 16;
    public static final int CRAFTING_SLOTS = MAX_ROWS * 9;
    public static final int PLAYER_SLOTS = MAX_ROWS * 9;

    private static final String CRAFTING_ROWS = "craftingPinsRows";
    private static final String PLAYER_ROWS = "playerPinsRows";
    private static final int LEGACY_PLAYER_SLOTS = 36;
    private static final int LEGACY_MAX_ROWS = 4;

    private final Runnable onChange;
    private final ObjectArrayList<AEKey> craftingPins = new ObjectArrayList<>();
    private final @Nullable AEKey[] playerPins = new AEKey[PLAYER_SLOTS];
    private int craftingRows;
    private int playerRows;

    TerminalPins(Runnable onChange) {
        this.onChange = onChange;
    }

    /** Newest first. */
    public List<AEKey> getCraftingPins() {
        return ObjectLists.unmodifiable(this.craftingPins);
    }

    public @Nullable AEKey getPlayerPin(int index) {
        return this.playerPins[index];
    }

    public int getCraftingRows() {
        return this.craftingRows;
    }

    public int getPlayerRows() {
        return this.playerRows;
    }

    public void recordCraft(AEKey key) {
        if (this.craftingRows == 0) return;
        this.craftingPins.remove(key);
        this.craftingPins.add(0, key);
        this.trimCraftingPins();
        this.onChange.run();
    }

    public void removeCraftingPin(int index) {
        if (index < 0 || index >= this.craftingPins.size()) return;
        this.craftingPins.remove(index);
        this.onChange.run();
    }

    /** A key already pinned in another player slot moves here, and this slot's old pin moves there. */
    public void setPlayerPin(int index, @Nullable AEKey key) {
        if (index < 0 || index >= PLAYER_SLOTS) return;
        final AEKey old = this.playerPins[index];
        if (Objects.equals(old, key)) return;
        if (key != null) {
            for (int i = 0; i < PLAYER_SLOTS; i++) {
                if (key.equals(this.playerPins[i])) {
                    this.playerPins[i] = old;
                    break;
                }
            }
        }
        this.playerPins[index] = key;
        this.onChange.run();
    }

    public void setRows(int craftingRows, int playerRows) {
        craftingRows = clampRows(craftingRows);
        playerRows = clampRows(playerRows);
        if (this.craftingRows == craftingRows && this.playerRows == playerRows) return;
        this.craftingRows = craftingRows;
        this.playerRows = playerRows;
        this.trimCraftingPins();
        this.onChange.run();
    }

    private void trimCraftingPins() {
        final int capacity = this.craftingRows * 9;
        if (this.craftingPins.size() > capacity) {
            this.craftingPins.size(capacity);
        }
    }

    public boolean isEmpty() {
        if (this.craftingRows != 0 || this.playerRows != 0 || !this.craftingPins.isEmpty()) return false;
        for (AEKey pin : this.playerPins) {
            if (pin != null) return false;
        }
        return true;
    }

    public static int clampRows(int rows) {
        return Math.max(0, Math.min(rows, MAX_ROWS));
    }

    public void load(NBTTagCompound data) {
        this.readFromNBT(data);
        this.onChange.run();
    }

    public void writeToNBT(NBTTagCompound data) {
        data.setInteger(CRAFTING_ROWS, this.craftingRows);
        data.setInteger(PLAYER_ROWS, this.playerRows);
        for (int i = 0; i < this.craftingPins.size(); i++) {
            data.setTag("#" + i, this.craftingPins.get(i).toNBT());
        }
        for (int i = 0; i < PLAYER_SLOTS; i++) {
            final AEKey pin = this.playerPins[i];
            if (pin != null) {
                data.setTag("#" + (CRAFTING_SLOTS + i), pin.toNBT());
            }
        }
    }

    void readFromNBT(NBTTagCompound data) {
        this.craftingPins.clear();
        Arrays.fill(this.playerPins, null);
        if (!data.hasKey(CRAFTING_ROWS)) {
            // Backward compatibility
            this.craftingRows = 0;
            this.playerRows = Math.max(0, Math.min(data.getInteger("pinsState"), LEGACY_MAX_ROWS));
            for (int i = 0; i < LEGACY_PLAYER_SLOTS; i++) {
                this.playerPins[i] = readPin(data, "#" + i);
            }
            return;
        }
        this.craftingRows = clampRows(data.getInteger(CRAFTING_ROWS));
        this.playerRows = clampRows(data.getInteger(PLAYER_ROWS));
        for (int i = 0; i < CRAFTING_SLOTS; i++) {
            final AEKey pin = readPin(data, "#" + i);
            if (pin != null && !this.craftingPins.contains(pin)) {
                this.craftingPins.add(pin);
            }
        }
        this.trimCraftingPins();
        for (int i = 0; i < PLAYER_SLOTS; i++) {
            this.playerPins[i] = readPin(data, "#" + (CRAFTING_SLOTS + i));
        }
    }

    private static @Nullable AEKey readPin(NBTTagCompound data, String name) {
        if (!data.hasKey(name, NBT.TAG_COMPOUND)) return null;
        final NBTTagCompound tag = data.getCompoundTag(name);
        if (tag.hasKey(AEKey.TYPE_FIELD, NBT.TAG_STRING)) {
            return AEKey.fromNBT(tag);
        }
        // Backward compatibility
        return AEItemKey.of(ItemStack.loadItemStackFromNBT(tag));
    }
}
