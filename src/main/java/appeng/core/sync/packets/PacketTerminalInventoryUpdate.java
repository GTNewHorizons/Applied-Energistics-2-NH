package appeng.core.sync.packets;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import com.github.luben.zstd.Zstd;
import com.github.luben.zstd.ZstdCompressCtx;
import com.github.luben.zstd.ZstdDecompressCtx;

import appeng.api.stacks.AEKey;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.container.implementations.TerminalInventoryEntry;
import appeng.core.AELog;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

@NullMarked
public class PacketTerminalInventoryUpdate extends AppEngPacket {

    private static final int UNCOMPRESSED_PACKET_BYTE_LIMIT = 16 * 1024 * 1024;
    private static final int INITIAL_BUFFER_SIZE = 2 * 1024;
    private static final int COMPRESSION_LEVEL = 1;
    private static final ThreadLocal<ZstdCompressCtx> COMPRESSOR = ThreadLocal
            .withInitial(() -> new ZstdCompressCtx().setLevel(COMPRESSION_LEVEL));
    private static final ThreadLocal<ZstdDecompressCtx> DECOMPRESSOR = ThreadLocal.withInitial(ZstdDecompressCtx::new);

    private final int windowId;
    private final boolean fullUpdate;
    private final List<TerminalInventoryEntry> entries;

    public PacketTerminalInventoryUpdate(final ByteBuf stream) throws IOException {
        this.windowId = stream.readInt();
        this.fullUpdate = stream.readBoolean();

        final byte[] compressed = new byte[stream.readableBytes()];
        stream.readBytes(compressed);
        final long size = Zstd.getFrameContentSize(compressed);
        if (size < 0 || size > Integer.MAX_VALUE - 8) {
            throw new IOException("Invalid terminal update size " + size);
        }
        final byte[] bytes = new byte[(int) size];
        DECOMPRESSOR.get().decompressByteArray(bytes, 0, bytes.length, compressed, 0, compressed.length);
        final ByteBuf uncompressed = Unpooled.wrappedBuffer(bytes);

        this.entries = new ArrayList<>();
        while (uncompressed.isReadable()) {
            final ByteBuf entry = uncompressed.readSlice(uncompressed.readInt());
            try {
                final long serial = entry.readLong();
                final AEKey what = AEKey.readKey(entry);
                this.entries.add(new TerminalInventoryEntry(serial, what, entry.readLong(), entry.readBoolean()));
            } catch (final RuntimeException | IOException e) {
                AELog.warn(e, "Skipped a terminal entry that could not be read");
            }
        }
    }

    private PacketTerminalInventoryUpdate(final int windowId, final boolean fullUpdate, final ByteBuf uncompressed) {
        this.windowId = windowId;
        this.fullUpdate = fullUpdate;
        this.entries = Collections.emptyList();

        final byte[] compressed = new byte[(int) Zstd.compressBound(uncompressed.readableBytes())];
        final int size = COMPRESSOR.get().compressByteArray(
                compressed,
                0,
                compressed.length,
                uncompressed.array(),
                uncompressed.arrayOffset() + uncompressed.readerIndex(),
                uncompressed.readableBytes());
        final ByteBuf data = Unpooled.buffer(Integer.BYTES * 2 + 1 + size);
        data.writeInt(this.getPacketID());
        data.writeInt(windowId);
        data.writeBoolean(fullUpdate);
        data.writeBytes(compressed, 0, size);
        this.configureWrite(data);
    }

    public static Builder builder(final int windowId, final boolean fullUpdate,
            final Consumer<PacketTerminalInventoryUpdate> sender) {
        return new Builder(windowId, fullUpdate, sender);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void clientPacketData(final INetworkInfo network, final AppEngPacket packet, final EntityPlayer player) {
        final GuiMEMonitorable gui = GuiMEMonitorable.forWindow(this.windowId);
        if (gui != null) {
            gui.postTerminalUpdate(this.fullUpdate, this.entries);
        }
    }

    public static final class Builder {

        private final int windowId;
        private final Consumer<PacketTerminalInventoryUpdate> sender;
        private boolean fullUpdate;
        private @Nullable ByteBuf uncompressed;

        private Builder(final int windowId, final boolean fullUpdate,
                final Consumer<PacketTerminalInventoryUpdate> sender) {
            this.windowId = windowId;
            this.fullUpdate = fullUpdate;
            this.sender = sender;
        }

        public void add(final TerminalInventoryEntry entry) throws IOException {
            final ByteBuf out = this.ensureBuffer();
            final int start = out.writerIndex();
            writeEntry(out, entry);
            if (start > 0 && out.writerIndex() > UNCOMPRESSED_PACKET_BYTE_LIMIT) {
                out.writerIndex(start);
                this.flush();
                writeEntry(this.ensureBuffer(), entry);
            }
        }

        public void finish() {
            if (this.fullUpdate || (this.uncompressed != null && this.uncompressed.isReadable())) {
                this.flush();
            }
        }

        private ByteBuf ensureBuffer() {
            ByteBuf out = this.uncompressed;
            if (out == null) {
                out = Unpooled.buffer(INITIAL_BUFFER_SIZE);
                this.uncompressed = out;
            }
            return out;
        }

        private void flush() {
            final ByteBuf out = this.uncompressed != null ? this.uncompressed : Unpooled.EMPTY_BUFFER;
            this.uncompressed = null;
            this.sender.accept(new PacketTerminalInventoryUpdate(this.windowId, this.fullUpdate, out));
            this.fullUpdate = false;
        }

        private static void writeEntry(final ByteBuf out, final TerminalInventoryEntry entry) throws IOException {
            final int start = out.writerIndex();
            try {
                out.writeInt(0);
                out.writeLong(entry.serial());
                AEKey.writeKey(out, entry.what());
                out.writeLong(entry.storedAmount());
                out.writeBoolean(entry.craftable());
            } catch (final IOException | RuntimeException e) {
                out.writerIndex(start);
                throw e;
            }
            out.setInt(start, out.writerIndex() - start - Integer.BYTES);
        }
    }
}
