package appeng.capabilities;

import java.util.stream.IntStream;

import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.gtnhlib.item.ImmutableItemStack;
import com.gtnewhorizon.gtnhlib.item.InsertionItemStack;
import com.gtnewhorizon.gtnhlib.item.InventoryIterator;
import com.gtnewhorizon.gtnhlib.item.SimpleItemIO;
import com.gtnewhorizon.gtnhlib.item.StandardInventoryIterator;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.helpers.DualityInterface;
import appeng.me.GridAccessException;
import appeng.parts.misc.PartInterface;
import appeng.tile.misc.TileInterface;

public class MEItemIO extends SimpleItemIO {

    private static final int[] SLOTS = IntStream.range(0, 9).toArray();

    private final DualityInterface duality;
    private final IEnergyGrid energyGrid;
    private final MEStorage storage;

    private final InsertionItemStack iteration = new InsertionItemStack();

    public MEItemIO(TileInterface iface) throws GridAccessException {
        this.energyGrid = iface.getProxy().getGrid().getCache(IEnergyGrid.class);
        this.storage = iface.getProxy().getGrid().<IStorageGrid>getCache(IStorageGrid.class).getInventory();

        this.duality = iface.getInterfaceDuality();
    }

    public MEItemIO(PartInterface iface) throws GridAccessException {
        this.energyGrid = iface.getProxy().getGrid().getCache(IEnergyGrid.class);
        this.storage = iface.getProxy().getGrid().<IStorageGrid>getCache(IStorageGrid.class).getInventory();

        this.duality = iface.getInterfaceDuality();
    }

    @Override
    public @Nullable InventoryIterator simulatedSinkIterator() {
        return null;
    }

    @Override
    public int store(ImmutableItemStack stack) {
        int rejected = insertIntoNetwork(stack);

        if (rejected == 0) return 0;

        iteration.set(stack, rejected);
        return super.store(iteration);
    }

    @Override
    protected @NonNull InventoryIterator iterator(int[] allowedSlots) {
        return new StandardInventoryIterator(this.duality.getStorage(), ForgeDirection.UNKNOWN, SLOTS, allowedSlots);
    }

    private int insertIntoNetwork(ImmutableItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;

        if (!duality.getProxy().isActive()) return stack.getStackSize();

        final long inserted = StorageHelper.poweredInsert(
                energyGrid,
                storage,
                AEItemKey.of(stack.toStack()),
                stack.getStackSize(),
                duality.getActionSource(),
                Actionable.MODULATE);

        return stack.getStackSize() - (int) inserted;
    }
}
