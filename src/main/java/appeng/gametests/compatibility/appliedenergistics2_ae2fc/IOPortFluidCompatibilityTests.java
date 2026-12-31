package appeng.gametests.compatibility.appliedenergistics2_ae2fc;

import static appeng.gametests.AEGameTestHelpers.assertActive;
import static appeng.gametests.AEGameTestHelpers.assertStoredFluidAmount;
import static appeng.gametests.AEGameTestHelpers.insertFluids;
import static appeng.gametests.AEGameTestHelpers.installDistributionCard;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import com.glodblock.github.loader.ItemAndBlockHolder;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

import appeng.api.config.FullnessMode;
import appeng.api.config.OperationMode;
import appeng.api.config.Settings;
import appeng.core.AppEng;
import appeng.helpers.ICellRestriction.CellRestrictionData;
import appeng.tile.storage.TileDrive;
import appeng.tile.storage.TileIOPort;

@GameTestHolder(value = AppEng.MOD_ID, requiredMods = "ae2fc")
public class IOPortFluidCompatibilityTests {

    private static final String IO_PORT_LABEL = "io_port";
    private static final String DRIVE_LABEL = "drive";

    // AE2FC fluid cells use the real IO port transfer path and the same base transfer budget as item cells.
    @GameTest(template = "ioport", timeoutTicks = 30)
    public static void noUpgradeTransfersTwoHundredFiftySixBucketsOfFluidPerTick(GameTestHelper helper) {
        TileIOPort ioport = helper.assertTileEntityPresent(TileIOPort.class, IO_PORT_LABEL);
        TileDrive drive = helper.assertTileEntityPresent(TileDrive.class, DRIVE_LABEL);
        Fluid water = FluidRegistry.WATER;
        helper.assertNotNull(water, "Water fluid should be registered");
        ItemStack sourceCell = fluidCell1k(helper);
        ItemStack driveCell = fluidCell1k(helper);
        insertFluids(helper, sourceCell, water, 300_000);

        helper.startSequence()
                .thenWaitUntilAtEnd(
                        "wait for AE2FC IO port network activation",
                        () -> assertActive(helper, ioport.getProxy(), "IO port network should become active"))
                .thenIdle(1).thenExecuteAtStart("insert AE2FC source and destination fluid cells", () -> {
                    helper.setSlot(DRIVE_LABEL, 0, driveCell);
                    helper.setSlot(IO_PORT_LABEL, 0, sourceCell);
                }).thenExecute("assert the first tick transfers exactly 256,000 mB", () -> {
                    helper.assertNotNull(
                            ioport.getStackInSlot(0),
                            "Fluid cell should remain in input after exhausting transfer budget");
                    assertStoredFluidAmount(helper, ioport.getStackInSlot(0), water, 44_000);
                    assertStoredFluidAmount(helper, drive.getStackInSlot(0), water, 256_000);
                }).thenSucceed();
    }

    @GameTest(template = "ioport", timeoutTicks = 40)
    public static void fillWaitsForBothRestrictedFluidTypes(GameTestHelper helper) {
        TileIOPort ioport = helper.assertTileEntityPresent(TileIOPort.class, IO_PORT_LABEL);
        ioport.getConfigManager().putSetting(Settings.OPERATION_MODE, OperationMode.FILL);
        ioport.getConfigManager().putSetting(Settings.FULLNESS_MODE, FullnessMode.FULL);
        ItemStack target = ItemAndBlockHolder.CELL1KM.stack();
        ItemAndBlockHolder.CELL1KM.setCellRestriction(target, new CellRestrictionData((byte) 2, 1000));
        installDistributionCard(target);
        ItemStack water = fluidCell1k(helper);
        ItemStack lava = fluidCell1k(helper);
        insertFluids(helper, water, FluidRegistry.WATER, 1000);
        insertFluids(helper, lava, FluidRegistry.LAVA, 1000);

        helper.startSequence()
                .thenWaitUntilAtEnd(
                        "wait for IO port network activation",
                        () -> assertActive(helper, ioport.getProxy(), "IO port network should become active"))
                .thenIdle(1).thenExecuteAtStart("supply only water", () -> {
                    helper.setSlot(DRIVE_LABEL, 0, water);
                    helper.setSlot(IO_PORT_LABEL, 0, target);
                }).thenIdle(3).thenExecute("supply lava after water reaches its limit", () -> {
                    helper.assertNotNull(ioport.getStackInSlot(0), "The cell should wait for lava");
                    assertStoredFluidAmount(helper, ioport.getStackInSlot(0), FluidRegistry.WATER, 500);
                    helper.setSlot(DRIVE_LABEL, 1, lava);
                }).thenWaitUntil("wait for both fluid types to fill", 20, () -> {
                    ItemStack output = ioport.getStackInSlot(6);
                    helper.assertNotNull(output, "The full fluid cell should move to output");
                    assertStoredFluidAmount(helper, output, FluidRegistry.WATER, 500);
                    assertStoredFluidAmount(helper, output, FluidRegistry.LAVA, 500);
                }).thenSucceed();
    }

    private static ItemStack fluidCell1k(GameTestHelper helper) {
        helper.assertNotNull(ItemAndBlockHolder.CELL1K, "AE2FC 1k fluid cell should be available");
        return ItemAndBlockHolder.CELL1K.stack();
    }
}
