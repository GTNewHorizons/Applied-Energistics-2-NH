package appeng.util;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

import com.google.common.io.ByteStreams;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.Unpooled;

/**
 * Reads NBT from packets with a limit on its size.
 */
public final class PacketNBT {

    /** Same as vanilla's limit for one packet */
    public static final int MAX_SIZE = 2 * 1024 * 1024;

    private static final int MAX_DEPTH = 512;

    private PacketNBT() {}

    /**
     * Reads what {@link CompressedStreamTools#writeCompressed} wrote.
     */
    public static NBTTagCompound readCompressed(final InputStream in, final int maxSize) throws IOException {
        final byte[] data;
        try (GZIPInputStream gzip = new GZIPInputStream(in)) {
            data = ByteStreams.toByteArray(ByteStreams.limit(gzip, maxSize));
        }
        return read(data, new NBTSizeTracker(maxSize));
    }

    /**
     * Reads what {@link cpw.mods.fml.common.network.ByteBufUtils#writeTag} wrote.
     */
    public static NBTTagCompound readTag(final ByteBuf buf) {
        final int length = buf.readShort();
        if (length < 0) return null;

        try {
            return readCompressed(new ByteBufInputStream(buf.readSlice(length)), MAX_SIZE);
        } catch (final IOException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /**
     * Reads the uncompressed NBT of an item or fluid stack, which has its length in front.
     */
    public static NBTTagCompound readStackTag(final ByteBuf buf) throws IOException {
        final int length = buf.readInt();
        if (length < 0 || length > buf.readableBytes()) {
            throw new IOException("Invalid NBT length " + length);
        }

        final byte[] data = new byte[length];
        buf.readBytes(data);
        return read(data, NBTSizeTracker.field_152451_a);
    }

    private static NBTTagCompound read(final byte[] data, final NBTSizeTracker tracker) throws IOException {
        try {
            final ByteBuf buf = Unpooled.wrappedBuffer(data);
            final byte type = buf.readByte();
            buf.skipBytes(buf.readUnsignedShort());
            checkTag(buf, type, 0);

            return CompressedStreamTools.func_152456_a(new DataInputStream(new ByteArrayInputStream(data)), tracker);
        } catch (final RuntimeException e) {
            throw new IOException(e);
        }
    }

    // NBTSizeTracker's count overflows on huge arrays, so check that the data is as long as it says
    private static void checkTag(final ByteBuf buf, final byte type, final int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("NBT is nested too deep");

        switch (type) {
            case NBT.TAG_BYTE -> buf.skipBytes(1);
            case NBT.TAG_SHORT -> buf.skipBytes(2);
            case NBT.TAG_INT, NBT.TAG_FLOAT -> buf.skipBytes(4);
            case NBT.TAG_LONG, NBT.TAG_DOUBLE -> buf.skipBytes(8);
            case NBT.TAG_BYTE_ARRAY -> buf.skipBytes(buf.readInt());
            case NBT.TAG_INT_ARRAY -> buf.skipBytes(Math.multiplyExact(buf.readInt(), 4));
            case NBT.TAG_STRING -> buf.skipBytes(buf.readUnsignedShort());
            case NBT.TAG_LIST -> {
                final byte elementType = buf.readByte();
                final int size = buf.readInt();
                for (int i = 0; i < size; i++) {
                    checkTag(buf, elementType, depth + 1);
                }
            }
            case NBT.TAG_COMPOUND -> {
                byte entryType;
                while ((entryType = buf.readByte()) != NBT.TAG_END) {
                    buf.skipBytes(buf.readUnsignedShort());
                    checkTag(buf, entryType, depth + 1);
                }
            }
            default -> throw new IOException("Unknown NBT type " + type);
        }
    }
}
