package thaumicenergistics.common.integration.tc;

import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.util.DimensionalCoord;
import thaumicenergistics.api.grid.IDigiVisSource;
import thaumicenergistics.common.parts.PartArcaneCraftingTerminal;
import thaumicenergistics.common.parts.PartCreativeVisInterface;
import thaumicenergistics.common.parts.PartVisInterface;
import thaumicenergistics.common.tiles.TileArcaneAssembler;

public final class VisLinkHelper {

    private static final List<Class<? extends IGridHost>> DEVICE_TYPES = Arrays.asList(
            PartVisInterface.class,
            PartCreativeVisInterface.class,
            PartArcaneCraftingTerminal.class,
            TileArcaneAssembler.class);

    private VisLinkHelper() {}

    private static @Nullable DigiVisSourceData getLink(IGridHost machine) {
        if (machine instanceof PartVisInterface part) return part.getP2PSourceData();
        if (machine instanceof PartArcaneCraftingTerminal terminal) return terminal.getVisSourceData();
        if (machine instanceof TileArcaneAssembler assembler) return assembler.getVisSourceData();
        return null;
    }

    public static int countLinkedDevices(IGrid grid, IDigiVisSource source) {
        int count = 0;
        for (Class<? extends IGridHost> type : DEVICE_TYPES) {
            for (IGridNode node : grid.getMachines(type)) {
                DigiVisSourceData link = getLink(node.getMachine());
                if (link != null && link.isSource(source)) count++;
            }
        }
        return count;
    }

    public static void addVisLinks(IGrid grid, BiConsumer<DimensionalCoord, DimensionalCoord> out) {
        for (Class<? extends IGridHost> type : DEVICE_TYPES) {
            for (IGridNode node : grid.getMachines(type)) {
                DigiVisSourceData link = getLink(node.getMachine());
                if (link == null) continue;
                IDigiVisSource source = link.tryGetSource(grid);
                if (source != null) out.accept(source.getLocation(), node.getGridBlock().getLocation());
            }
        }
    }
}
