package appeng.items.contents;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.gtnhlib.item.ItemStackNBT;

@NullMarked
public final class PinsHolder {

    private static final String NBT_NAME = "pins";
    private static final String PLAYER_ID = "playerId";

    private final Map<UUID, TerminalPins> pinsByPlayer = new HashMap<>();
    private final Runnable onChange;

    public PinsHolder(Consumer<PinsHolder> onChange) {
        this.onChange = () -> onChange.accept(this);
    }

    public static PinsHolder ofStack(ItemStack stack) {
        final PinsHolder holder = new PinsHolder(h -> h.writeToStack(stack));
        holder.readTagList(ItemStackNBT.getTagList(stack, NBT_NAME, NBT.TAG_COMPOUND));
        return holder;
    }

    public TerminalPins getPins(EntityPlayer player) {
        return this.getPins(player.getPersistentID());
    }

    private TerminalPins getPins(UUID playerId) {
        return this.pinsByPlayer.computeIfAbsent(playerId, k -> new TerminalPins(this.onChange));
    }

    public void writeToNBT(NBTTagCompound data) {
        final NBTTagList list = this.toTagList();
        if (list.tagCount() == 0) {
            data.removeTag(NBT_NAME);
        } else {
            data.setTag(NBT_NAME, list);
        }
    }

    public void readFromNBT(NBTTagCompound data) {
        this.readTagList(data.getTagList(NBT_NAME, NBT.TAG_COMPOUND));
    }

    private void writeToStack(ItemStack stack) {
        final NBTTagList list = this.toTagList();
        if (list.tagCount() == 0) {
            ItemStackNBT.removeTag(stack, NBT_NAME);
        } else {
            ItemStackNBT.setTagList(stack, NBT_NAME, list);
        }
    }

    private NBTTagList toTagList() {
        final NBTTagList list = new NBTTagList();
        this.pinsByPlayer.forEach((id, pins) -> {
            if (pins.isEmpty()) return;
            final NBTTagCompound tag = new NBTTagCompound();
            tag.setString(PLAYER_ID, id.toString());
            pins.writeToNBT(tag);
            list.appendTag(tag);
        });
        return list;
    }

    private void readTagList(@Nullable NBTTagList list) {
        this.pinsByPlayer.clear();
        if (list == null) return;
        for (int i = 0; i < list.tagCount(); i++) {
            final NBTTagCompound tag = list.getCompoundTagAt(i);
            this.getPins(UUID.fromString(tag.getString(PLAYER_ID))).readFromNBT(tag);
        }
    }
}
