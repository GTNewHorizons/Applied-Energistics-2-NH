package thaumicenergistics.common.integration.tc;

import java.lang.ref.WeakReference;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import appeng.api.networking.IGrid;
import appeng.api.util.DimensionalCoord;
import appeng.util.Platform;
import thaumicenergistics.api.grid.IDigiVisSource;
import thaumicenergistics.common.registries.ThEStrings;

public class DigiVisSourceData {

    private static final String NBT_KEY_HAS_DATA = "hasData";
    private static final String NBT_KEY_DATA = "data";
    private static final String NBT_KEY_UID = "uid";

    public static final String SOURCE_UNLOC_NAME = ThEStrings.Gui_DigiVisSource.getUnlocalized();

    private record Address(int dimension, int x, int y, int z, ForgeDirection side, long uid) {

        private static Address of(IDigiVisSource source) {
            DimensionalCoord location = source.getLocation();
            return new Address(
                    location.getWorld().provider.dimensionId,
                    location.x,
                    location.y,
                    location.z,
                    source.getSide(),
                    source.getUID());
        }

        private @Nullable IDigiVisSource findSource() {
            World world = DimensionManager.getWorld(dimension);
            if (world == null || !world.blockExists(x, y, z)) return null;

            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile == null || tile.isInvalid()) return null;

            Object target = side == ForgeDirection.UNKNOWN ? tile : Platform.getPartFromTE(tile, side);
            return target instanceof IDigiVisSource source && source.getUID() == uid ? source : null;
        }
    }

    private @Nullable Address address;
    private WeakReference<IDigiVisSource> cachedSource = new WeakReference<>(null);

    public DigiVisSourceData() {}

    public DigiVisSourceData(final IDigiVisSource source) {
        if (source != null) address = Address.of(source);
    }

    public void clearData() {
        address = null;
        cachedSource.clear();
    }

    public boolean hasSourceData() {
        return address != null;
    }

    /** Returns the saved x, y and z coordinates, or {@code null} if no link exists. */
    public int @Nullable [] getSourcePosition() {
        return address == null ? null : new int[] { address.x, address.y, address.z };
    }

    /** Returns the saved dimension ID, or {@link Integer#MIN_VALUE} if no link exists. */
    public int getSourceDimension() {
        return address == null ? Integer.MIN_VALUE : address.dimension;
    }

    /** Checks whether the saved UID and address match the given source. */
    public boolean isSource(final IDigiVisSource source) {
        // Check the UID first so we skip the address lookup for unrelated devices.
        return address != null && source != null
                && address.uid == source.getUID()
                && address.equals(Address.of(source));
    }

    /** Returns the linked source on the destination grid, or {@code null} if unavailable. */
    public @Nullable IDigiVisSource tryGetSource(final @Nullable IGrid destinationGrid) {
        if (address == null || destinationGrid == null) return null;

        IDigiVisSource cached = cachedSource.get();
        if (cached != null && cached.getUID() == address.uid && destinationGrid.equals(cached.getGrid())) {
            return cached;
        }

        cachedSource.clear();
        IDigiVisSource source = address.findSource();
        if (source == null || !destinationGrid.equals(source.getGrid())) return null;

        cachedSource = new WeakReference<>(source);
        return source;
    }

    boolean tryLink(NBTTagCompound tag, Predicate<DigiVisSourceData> validator) {
        // Reading NBT clears the old address, so validate the card on a separate instance.
        DigiVisSourceData candidate = new DigiVisSourceData();
        candidate.readFromNBT(tag);
        if (!candidate.hasSourceData() || !validator.test(candidate)) return false;

        address = candidate.address;
        cachedSource = candidate.cachedSource;
        return true;
    }

    public void readFromNBT(final @Nullable NBTTagCompound tag) {
        clearData();
        if (tag == null || !tag.getBoolean(NBT_KEY_HAS_DATA)
                || !tag.hasKey(NBT_KEY_UID, NBT.TAG_LONG)
                || !tag.hasKey(NBT_KEY_DATA, NBT.TAG_INT_ARRAY))
            return;

        int[] info = tag.getIntArray(NBT_KEY_DATA);
        if (info.length < 5 || info[4] < 0 || info[4] > ForgeDirection.UNKNOWN.ordinal()) return;

        address = new Address(
                info[0],
                info[1],
                info[2],
                info[3],
                ForgeDirection.getOrientation(info[4]),
                tag.getLong(NBT_KEY_UID));
    }

    public void readFromNBT(final NBTTagCompound data, final String name) {
        readFromNBT(data.getCompoundTag(name));
    }

    public NBTTagCompound writeToNBT() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean(NBT_KEY_HAS_DATA, hasSourceData());
        if (address != null) {
            tag.setIntArray(
                    NBT_KEY_DATA,
                    new int[] { address.dimension, address.x, address.y, address.z, address.side.ordinal() });
            tag.setLong(NBT_KEY_UID, address.uid);
        }
        return tag;
    }

    public void writeToNBT(final NBTTagCompound data, final String name) {
        data.setTag(name, writeToNBT());
    }
}
