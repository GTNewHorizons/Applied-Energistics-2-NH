package appeng.tile.misc;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.gtnhlib.item.ItemStackNBT;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.IPowerChannelState;
import appeng.api.implementations.items.IStorageCell;
import appeng.api.implementations.tiles.IColorableTile;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkBootingStatusChange;
import appeng.api.networking.events.MENetworkEventSubscribe;
import appeng.api.networking.events.MENetworkPowerStatusChange;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.ConfigInventory;
import appeng.api.storage.IConfigInventoryHost;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.MEMonitorHandler;
import appeng.api.storage.StackConfigInventory;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.api.util.AEColor;
import appeng.container.implementations.ContainerSuperMEReplenisher;
import appeng.me.GridAccessException;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.MEInventoryWrapper;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.grid.AENetworkTile;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.util.Platform;
import appeng.util.item.IAEStackList;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

public class TileSuperMEReplenisher extends AENetworkTile
        implements IMEInventory<IAEStack<?>>, IConfigInventoryHost, IPowerChannelState, IGridTickable, IColorableTile {

    public static final int MAX_TICK_RATE = 10_000;

    private final IAEStackList storage = new IAEStackList(true);
    private final IAEStackList out = new IAEStackList(true);
    private final StackConfigInventory config = new StackConfigInventory(this, 3 * 9, StorageName.CONFIG) {

        @Override
        public void setStack(int n, @Nullable GenericStack stack) {
            if (haveSame(n, stack)) return;
            if (Platform.isServer() && TileSuperMEReplenisher.this.onConfigChange(n, stack)) return;
            super.setStack(n, stack);
        }
    };

    private final Object2IntOpenHashMap<IAEStackType<?>> unusedCount = new Object2IntOpenHashMap<>();
    private final Map<IAEStackType<?>, ReplenisherMonitor<?>> monitors = new HashMap<>();

    private long totalBytes = 0;
    private long usedBytes = 0;

    private int tickRate = 120;
    private double threshold = 0.5;

    private boolean unlimited = false;
    private boolean isPowered = false;

    private int status = 0;
    private AEColor paintedColor = AEColor.Transparent;

    private final BaseActionSource src = new MachineSource(this);

    private final AppEngInternalInventory cells = new AppEngInternalInventory(null, 6) {

        @Override
        public ItemStack decrStackSize(int slot, int qty) {
            TileSuperMEReplenisher.this.removeCell(this.getStackInSlot(slot));
            return super.decrStackSize(slot, qty);
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack newItemStack) {
            TileSuperMEReplenisher.this.removeCell(this.getStackInSlot(slot));
            TileSuperMEReplenisher.this.addCell(newItemStack);
            super.setInventorySlotContents(slot, newItemStack);
        }

        @Override
        public void markDirty() {
            TileSuperMEReplenisher.this.markDirty();
        }
    };

    public TileSuperMEReplenisher() {
        this.getProxy().setFlags(GridFlags.REQUIRE_CHANNEL);
        this.getProxy().setIdlePowerUsage(4.0);
    }

    @Override
    public TickingRequest getTickingRequest(IGridNode node) {
        return new TickingRequest(this.tickRate, this.tickRate, false, false);
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int TicksSinceLastCall) {
        try {
            if (this.getProxy().isActive()) return this.doWork(this.getProxy().getStorage());
        } catch (final GridAccessException ignored) {}
        return TickRateModulation.SAME;
    }

    private void updateTickRate() {
        try {
            this.getProxy().getTick().updateTickRate(this.getGridNode(ForgeDirection.UNKNOWN));
        } catch (Exception ignored) {}
    }

    @TileEvent(TileEventType.TICK)
    public void tick() {
        if (Platform.isServer() && this.status != 0) {
            this.status = 0;
            this.markForUpdate();
        }
    }

    @TileEvent(TileEventType.NETWORK_READ)
    public boolean readFromStream_TileSuperMEReplenisher(final ByteBuf data) {
        final boolean oldPower = this.isPowered;
        final int oldStatus = this.status;
        final AEColor oldPaintedColor = this.paintedColor;
        this.isPowered = data.readBoolean();
        this.status = data.readInt();
        this.paintedColor = AEColor.fromOrdinal(data.readByte());
        this.getProxy().setColor(this.paintedColor);
        return this.isPowered != oldPower || this.status != oldStatus || this.paintedColor != oldPaintedColor;
    }

    @TileEvent(TileEventType.NETWORK_WRITE)
    public void writeToStream_TileSuperMEReplenisher(final ByteBuf data) {
        data.writeBoolean(isActive());
        data.writeInt(this.status);
        data.writeByte(this.paintedColor.ordinal());
    }

    @TileEvent(TileEventType.WORLD_NBT_READ)
    public void readFromNBTEvent(NBTTagCompound data) {
        this.config.readFromNBT(data, "config");
        this.cells.readFromNBT(data, "cells");

        final int color = data.hasKey("paintedColor", Constants.NBT.TAG_BYTE) ? data.getByte("paintedColor")
                : AEColor.Transparent.ordinal();
        this.paintedColor = color >= 0 && color < AEColor.VALUES.length ? AEColor.fromOrdinal(color)
                : AEColor.Transparent;
        this.getProxy().setColor(this.paintedColor);

        if (data.hasKey("threshold")) this.threshold = data.getDouble("threshold");
        if (data.hasKey("tickRate")) this.setTickRate(data.getInteger("tickRate"));
        Platform.readAEStackListNBT(this.storage, data.getTagList("storage", Constants.NBT.TAG_COMPOUND));
        Platform.readAEStackListNBT(this.out, data.getTagList("out", Constants.NBT.TAG_COMPOUND));

        this.countBytes();
        this.countUsedBytes();
    }

    @TileEvent(TileEventType.WORLD_NBT_WRITE)
    public NBTTagCompound writeToNBTEvent(NBTTagCompound data) {
        this.config.writeToNBT(data, "config");
        this.cells.writeToNBT(data, "cells");

        data.setByte("paintedColor", (byte) this.paintedColor.ordinal());
        data.setDouble("threshold", this.threshold);
        data.setInteger("tickRate", this.tickRate);
        data.setTag("storage", Platform.writeAEStackListNBT(this.storage));
        data.setTag("out", Platform.writeAEStackListNBT(this.out));

        return data;
    }

    @MENetworkEventSubscribe
    public void stateChange(final MENetworkPowerStatusChange p) {
        this.updatePowerState();
    }

    @MENetworkEventSubscribe
    public final void bootingRender(final MENetworkBootingStatusChange c) {
        this.updatePowerState();
    }

    private TickRateModulation doWork(final IStorageGrid storage) {
        for (int i = 0; i < this.config.getSizeInventory(); i++) {
            final GenericStack config = this.config.getStack(i);
            if (config == null || config.getAmount() < 1) continue;
            final IAEStack<?> stored = this.storage.findPrecise(config.toAEStack());

            final long configSize = config.getAmount();
            final long storedSize = stored == null ? 0 : stored.getStackSize();

            if (((double) storedSize / configSize) < this.threshold) {
                toRequest(config.getKey().toAEStack(configSize - storedSize), storage);
            } else if (storedSize > configSize) {
                toReturn(config.getKey().toAEStack(storedSize - configSize), storage, this.storage);
            }
        }

        this.refund(this.out);

        return TickRateModulation.SAME;
    }

    private boolean haveSame(final int n, final @Nullable GenericStack stack) {
        if (stack == null) return false;
        for (int i = 0; i < this.config.getSizeInventory(); i++) {
            if (i == n) continue;
            if (stack.getKey().equals(this.config.getKey(i))) return true;
        }

        return false;
    }

    private boolean onConfigChange(final int slots, final @Nullable GenericStack newStack) {
        try {
            final IStorageGrid storage = this.getProxy().getStorage();
            final GenericStack current = this.config.getStack(slots);
            if (current == null) return false;
            final IAEStack<?> currentConfig = current.toAEStack();
            if (newStack != null && current.getKey().equals(newStack.getKey())) {
                final long currentConfigSize = current.getAmount();
                final long newConfigSize = newStack.getAmount();

                if (currentConfigSize > newConfigSize) {
                    final IAEStack<?> stored = this.get(currentConfig);
                    if (stored == null) return false;
                    final long storedSize = stored.getStackSize();
                    if (storedSize > newConfigSize) {
                        final long newSize = storedSize - newConfigSize;
                        final IAEStack<?> tempStack = stored.copy();
                        tempStack.setStackSize(newSize);
                        this.toReturn(tempStack, storage, this.storage);
                        return stored.getStackSize() > newConfigSize;
                    }
                    return false;
                } else {
                    this.doWork(storage);
                    return false;
                }
            } else {
                this.toReturn(currentConfig, storage, this.storage);
                final IAEStack<?> stored = this.get(currentConfig);
                return !(stored == null || stored.getStackSize() == 0);
            }
        } catch (final GridAccessException ignored) {}
        return true;
    }

    private IAEStack<?> get(final IAEStack<?> aes) {
        return this.storage.findPrecise(aes);
    }

    private void toRequest(final IAEStack<?> aes, final IStorageGrid storage) {
        final IAEStack<?> notAllowed = this.injectItems(aes, Actionable.SIMULATE, this.storage, this.src);

        if (notAllowed != null) {
            final long requestSize = aes.getStackSize();
            final long notAllowedSize = notAllowed.getStackSize();
            aes.setStackSize(requestSize - notAllowedSize);
        }

        final long extracted = storage.getInventory()
                .extract(aes.getKey(), aes.getStackSize(), Actionable.MODULATE, this.src);
        if (extracted > 0) {
            this.injectItems(aes.copy().setStackSize(extracted), Actionable.MODULATE, this.storage, this.src);
        }
    }

    private void toReturn(final IAEStack<?> aes, final IStorageGrid storage, final IAEStackList target) {
        final IAEStack<?> allowed = this.extractItems(aes, Actionable.MODULATE, target, this.src);
        this.returnToNetwork(allowed, storage, target);
    }

    private void refund(final IAEStackList fList) {
        try {
            final IStorageGrid storage = this.getProxy().getStorage();
            fList.forEach(
                    listItem -> this.returnToNetwork(
                            this.extractItems(listItem, Actionable.MODULATE, fList, this.src),
                            storage,
                            fList));
        } catch (final GridAccessException ignored) {}
    }

    private void returnToNetwork(final IAEStack<?> stack, final IStorageGrid storage, final IAEStackList source) {
        if (stack == null) return;
        final long inserted = storage.getInventory()
                .insert(stack.getKey(), stack.getStackSize(), Actionable.MODULATE, this.src);
        if (inserted < stack.getStackSize()) {
            this.injectItems(
                    stack.copy().setStackSize(stack.getStackSize() - inserted),
                    Actionable.MODULATE,
                    source,
                    this.src);
        }
    }

    public void fullRefund() {
        this.refund(this.storage);
        this.refund(this.out);
    }

    private long getCellBytes(final ItemStack is) {
        if (is != null && is.getItem() instanceof IStorageCell baseCell) {
            return baseCell.getBytesLong(is);
        }

        return 0;
    }

    private void removeCell(final ItemStack is) {
        final long newBytes = this.getCellBytes(is);
        this.totalBytes -= newBytes;

        if (this.totalBytes < Long.MAX_VALUE / 16) {
            this.unlimited = false;
            this.countUsedBytes();
        }

        this.updatePowerDraw();
    }

    private void addCell(final ItemStack is) {
        final long newBytes = this.getCellBytes(is);
        this.totalBytes += newBytes;
        if (this.totalBytes >= Long.MAX_VALUE / 16) this.unlimited = true;
        this.updatePowerDraw();
    }

    private void updatePowerDraw() {
        final double powerDraw;
        if (this.unlimited) powerDraw = 1;
        else powerDraw = Math.sqrt(Math.pow(this.totalBytes, 0.576D));
        this.getProxy().setIdlePowerUsage(powerDraw);
    }

    private void updatePowerState() {
        boolean newState = false;
        try {
            newState = this.getProxy().isActive()
                    && this.getProxy().getEnergy().extractAEPower(1, Actionable.SIMULATE, PowerMultiplier.CONFIG)
                            > 0.0001;
        } catch (final GridAccessException ignored) {}
        if (newState != this.isPowered) {
            this.isPowered = newState;
            this.markForUpdate();
        }
    }

    @Override
    public IAEStack<?> getAvailableItem(final IAEStack<?> aes, int iteration) {
        IAEStack<?> result = this.storage.findPrecise(aes);
        if (result == null) return null;
        return result.copy();
    }

    @Override
    public IItemList<IAEStack<?>> getAvailableItems(IItemList<IAEStack<?>> out, int iteration) {
        final IAEStackType<?> outStackType = out.getStackType();
        this.storage.forEach(aes -> { if (aes.getStackType().equals(outStackType)) out.add(aes); });
        return out;
    }

    @Override
    public IItemList<IAEStack<?>> getAvailableItems(IItemList<IAEStack<?>> out, int iteration,
            Optional<Predicate<IAEStack<?>>> filter) {
        final IAEStackType<?> outStackType = out.getStackType();
        this.storage.forEach(aes -> {
            if (aes.getStackType().equals(outStackType)) {
                if (!filter.isPresent() || filter.get().test(aes)) {
                    out.add(aes);
                }
            }
        });
        return out;
    }

    @Override
    public IAEStack<?> injectItems(IAEStack<?> input, Actionable type, BaseActionSource src) {
        return this.injectItems(input, type, this.out, src);
    }

    private IAEStack<?> injectItems(final IAEStack<?> input, final Actionable type, final IAEStackList target,
            final BaseActionSource source) {
        if (input == null) return null;

        final long freeBytes = this.totalBytes - this.usedBytes;

        final IAEStackType<?> stackType = input.getStackType();
        final int typeWeight = stackType.getAmountPerByte();
        final long stackSize = input.getStackSize();
        final int unusedCount = this.unusedCount.getOrDefault(stackType, 0);

        if (freeBytes < 0 || freeBytes == 0 && unusedCount == 0) return input;

        final int freeUnusedCount = unusedCount == 0 ? 0 : typeWeight - unusedCount;

        final long needBytes;
        final int newUnusedCount;
        if (stackSize > freeUnusedCount) {
            final long toCountSize = stackSize - freeUnusedCount;
            needBytes = bytesFor(toCountSize, typeWeight);
            newUnusedCount = remainderInLastByte(toCountSize, typeWeight);
        } else {
            needBytes = 0;
            newUnusedCount = (int) ((unusedCount + stackSize) % typeWeight);
        }

        if (type == Actionable.SIMULATE) {
            if (freeBytes >= needBytes) return null;
            else {
                final IAEStack<?> notAllowed = input.copy();
                notAllowed.setStackSize(input.getStackSize() - ((freeBytes * typeWeight) + freeUnusedCount));
                return notAllowed;
            }
        } else {
            this.status = 1;
            this.markForUpdate();

            if (freeBytes >= needBytes) {
                if (!this.unlimited) {
                    this.unusedCount.put(stackType, newUnusedCount);
                    this.usedBytes += needBytes;
                }

                target.add(input);
                if (target == this.storage) this.postStorageChange(input, input.getStackSize(), source);
                return null;
            } else {
                final IAEStack<?> notAllowed = input.copy();
                final IAEStack<?> allowed = input.copy();

                if (!this.unlimited) {
                    final long newNeedBytes = freeBytes * typeWeight;
                    notAllowed.setStackSize(input.getStackSize() - (newNeedBytes + freeUnusedCount));
                    allowed.setStackSize(input.getStackSize() - notAllowed.getStackSize());

                    this.usedBytes += freeBytes;
                    this.unusedCount.put(stackType, 0);
                }

                target.add(allowed);
                if (target == this.storage) this.postStorageChange(allowed, allowed.getStackSize(), source);
                return notAllowed;
            }
        }
    }

    @Override
    public IAEStack<?> extractItems(IAEStack<?> request, Actionable mode, BaseActionSource src) {
        return this.extractItems(request, mode, this.storage, src);
    }

    private IAEStack<?> extractItems(final IAEStack<?> request, final Actionable mode, final IAEStackList target,
            final BaseActionSource source) {
        if (request == null) return null;

        final IAEStackType<?> stackType = request.getStackType();
        final IAEStack<?> stack = target.findPrecise(request);
        if (stack == null) return null;

        final long stackSize = stack.getStackSize();
        if (stackSize <= 0) return null;

        long requestSize = request.getStackSize();
        final IAEStack<?> ret = request.copy();

        if (stackSize < requestSize) {
            ret.setStackSize(stackSize);
            requestSize = stackSize;
        }

        if (mode == Actionable.MODULATE) {
            this.status = -1;
            this.markForUpdate();

            stack.decStackSize(requestSize);
            if (!this.unlimited) {
                final int typeWeight = stackType.getAmountPerByte();
                final int unusedCount = this.unusedCount.getOrDefault(stackType, 0);

                final int freeInPartialByte = unusedCount == 0 ? 0 : typeWeight - unusedCount;
                final long partialByte = freeInPartialByte + requestSize % typeWeight;
                final long freedBytes = requestSize / typeWeight + partialByte / typeWeight;
                final int newFreeInPartialByte = (int) (partialByte % typeWeight);
                final int newUnusedCount = newFreeInPartialByte == 0 ? 0 : typeWeight - newFreeInPartialByte;

                this.usedBytes -= freedBytes;
                this.unusedCount.put(stackType, newUnusedCount);
            }

            if (target == this.storage) this.postStorageChange(ret, -requestSize, source);
        }

        return ret;
    }

    private void countUsedBytes() {
        this.usedBytes = 0;
        this.unusedCount.clear();

        this.storage.forEach(this::countUsedBytes);
        this.out.forEach(this::countUsedBytes);

        for (final int remainder : this.unusedCount.values()) {
            if (remainder != 0) this.usedBytes++;
        }
    }

    private void countUsedBytes(final IAEStack<?> stack) {
        final IAEStackType<?> stackType = stack.getStackType();
        final int typeWeight = stackType.getAmountPerByte();
        final long count = stack.getStackSize();
        final long remainder = this.unusedCount.getOrDefault(stackType, 0) + count % typeWeight;

        this.usedBytes += count / typeWeight + remainder / typeWeight;
        this.unusedCount.put(stackType, remainderInLastByte(remainder, typeWeight));
    }

    static long bytesFor(final long amount, final int amountPerByte) {
        return amount / amountPerByte + (amount % amountPerByte == 0 ? 0 : 1);
    }

    static int remainderInLastByte(final long amount, final int amountPerByte) {
        return (int) (amount % amountPerByte);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    public IMEMonitor<?> getMonitor(final IAEStackType<?> type) {
        return this.monitors.computeIfAbsent(
                type,
                stackType -> new ReplenisherMonitor(
                        new MEInventoryHandler(new MEInventoryWrapper(this, stackType), stackType)));
    }

    private void postStorageChange(final IAEStack<?> stack, final long amount, final BaseActionSource source) {
        final ReplenisherMonitor<?> monitor = this.monitors.get(stack.getStackType());
        if (monitor == null) return;

        final IAEStack<?> change = stack.copy();
        change.setStackSize(amount);
        monitor.postChange(change, source);
    }

    private static final class ReplenisherMonitor<T extends IAEStack<T>> extends MEMonitorHandler<T> {

        private ReplenisherMonitor(final IMEInventoryHandler<T> handler) {
            super(handler);
        }

        @Override
        public T injectItems(final T input, final Actionable mode, final BaseActionSource source) {
            // Bypass superclass notifications: the tile posts changes from its shared mutation paths.
            return this.getHandler().injectItems(input, mode, source);
        }

        @Override
        public T extractItems(final T request, final Actionable mode, final BaseActionSource source) {
            return this.getHandler().extractItems(request, mode, source);
        }

        private void postChange(final IAEStack<?> change, final BaseActionSource source) {
            this.postChangesToListeners(Collections.singletonList(change), source);
        }
    }

    private void countBytes() {
        this.totalBytes = 0;
        for (int i = 0; i < this.cells.getSizeInventory(); i++) {
            this.totalBytes += this.getCellBytes(this.cells.getStackInSlot(i));
        }

        if (this.totalBytes >= Long.MAX_VALUE / 16) this.unlimited = true;
    }

    @Override
    public void onChangeConfigInventory(ConfigInventory inv, int slot) {
        if (this.isClientSide()) {
            return;
        }

        this.markDirty();
    }

    @Override
    public void getDrops(World w, int x, int y, int z, List<ItemStack> drops) {
        this.fullRefund();

        for (int i = 0; i < this.cells.getSizeInventory(); i++) {
            final ItemStack cell = this.cells.getStackInSlot(i);
            if (cell != null) drops.add(cell);
        }

        this.zeroVoid(drops);
    }

    private void zeroVoid(final IAEStackList fList, final List<ItemStack> drops) {
        final ItemStack container = AEApi.instance().definitions().items().itemMEStackPacket().maybeStack(1).get();
        fList.forEach(listItem -> {
            final ItemStack is = container.copy();
            Platform.writeStackNBT(listItem, ItemStackNBT.get(is));
            drops.add(is);
        });
    }

    public void zeroVoid(final List<ItemStack> drops) {
        this.zeroVoid(this.storage, drops);
        this.zeroVoid(this.out, drops);
    }

    @Override
    public boolean isPowered() {
        return this.isPowered;
    }

    @Override
    public boolean isActive() {
        return this.isPowered;
    }

    @Override
    public ConfigInventory getAEInventoryByName(StorageName name) {
        if (name == StorageName.CONFIG) return this.config;
        return null;
    }

    public ContainerSuperMEReplenisher.Stored getStorage() {
        return new ContainerSuperMEReplenisher.Stored(this.storage);
    }

    public AppEngInternalInventory getCellInventory() {
        return this.cells;
    }

    public long getTotalBytes() {
        return this.totalBytes;
    }

    public long getUsedBytes() {
        if (this.unlimited) this.countUsedBytes();
        return this.usedBytes;
    }

    public int getStatus() {
        return this.status;
    }

    @Override
    public AEColor getColor() {
        return this.paintedColor;
    }

    @Override
    public boolean recolourBlock(final ForgeDirection side, final AEColor newPaintedColor, final EntityPlayer who) {
        if (this.paintedColor == newPaintedColor) {
            return false;
        }
        this.paintedColor = newPaintedColor;
        this.getProxy().setColor(this.paintedColor);
        final IGridNode node = this.getGridNode(side);
        if (node != null) {
            node.updateState();
        }
        this.markDirty();
        this.markForUpdate();
        return true;
    }

    public void setTickRate(final int tickRate) {
        this.tickRate = MathHelper.clamp_int(tickRate, 1, MAX_TICK_RATE);
        this.updateTickRate();
    }

    public int getTickRate() {
        return this.tickRate;
    }

    public void setThreshold(final double threshold) {
        this.threshold = threshold;
    }

    public double getThreshold() {
        return this.threshold;
    }
}
