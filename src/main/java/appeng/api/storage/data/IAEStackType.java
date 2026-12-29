package appeng.api.storage.data;

import java.io.IOException;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

import org.jetbrains.annotations.Range;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypeRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.ObjectLongPair;

public interface IAEStackType<T extends IAEStack> {

    String getId();

    /**
     * The key type for this stack type. Goes away together with {@link IAEStackType}.
     */
    default AEKeyType getKeyType() {
        final AEKeyType type = AEKeyTypeRegistry.get(this.getId());
        if (type == null) {
            throw new IllegalStateException("No AE key type is registered for stack type " + this.getId());
        }
        return type;
    }

    String getDisplayName();

    String getDisplayUnit();

    T loadStackFromNBT(NBTTagCompound tag);

    T loadStackFromByte(ByteBuf buffer) throws IOException;

    IItemList<T> createList();

    default IItemList<T> createPrimitiveList() {
        return this.createList();
    }

    @Range(from = 1, to = Integer.MAX_VALUE)
    int getAmountPerUnit();

    default EnumChatFormatting getColorDefinition() {
        return EnumChatFormatting.AQUA;
    }

    boolean isContainerItemForType(@Nullable ItemStack container);

    /**
     * @param container container item for this type
     * @return AEStack with correct stack size
     */
    @Nullable
    T getStackFromContainerItem(@NonNull ItemStack container);

    /**
     * mainly used for GT Fluid Display and TC4 aspect item
     *
     * @param itemStack should not be container
     * @return AEStack
     */
    @Nullable
    T convertStackFromItem(@NonNull ItemStack itemStack);

    /**
     * @param container container item for this type
     * @param stack     type for capacity. For containers that only accept certain types.
     * @return capacity for stack in param
     */
    long getContainerItemCapacity(@NonNull ItemStack container, @NonNull T stack);

    /**
     * @param stack to drain with amount
     * @return drained container and drained amount, or null if not drained
     */
    @NonNull
    ObjectLongPair<ItemStack> drainStackFromContainer(@NonNull ItemStack container, @NonNull T stack);

    /**
     * @param container filled container
     * @return empty container
     */
    @Nullable
    ItemStack clearFilledContainer(@NonNull ItemStack container);

    /**
     * @return filled container and amount
     */
    @NonNull
    ObjectLongPair<ItemStack> fillContainer(@NonNull ItemStack container, @NonNull T stack);

    /**
     * Gets the texture resource location for the button representing this stack type. Primarily used for terminal
     * buttons.
     *
     * @return The texture resource location for the button
     */
    @SideOnly(Side.CLIENT)
    ResourceLocation getButtonTexture();

    /**
     * Gets the icon for the button representing this stack type. Primarily used for terminal buttons.
     *
     * @return The icon for the button
     */
    @SideOnly(Side.CLIENT)
    IIcon getButtonIcon();

    T getTestStack();

    int getAmountPerByte();
}
