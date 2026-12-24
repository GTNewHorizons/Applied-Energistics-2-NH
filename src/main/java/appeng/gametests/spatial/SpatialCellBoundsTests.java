package appeng.gametests.spatial;

import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

import appeng.api.AEApi;
import appeng.api.definitions.IBlocks;
import appeng.api.implementations.items.ISpatialStorageCell;
import appeng.api.util.WorldCoord;
import appeng.core.AppEng;
import appeng.spatial.StorageWorldProvider;
import appeng.tile.spatial.TileSpatialLinkChamber;
import io.netty.channel.embedded.EmbeddedChannel;

@GameTestHolder(AppEng.MOD_ID)
public class SpatialCellBoundsTests {

    private static final TestPos POWER = new TestPos(0, 0, 0);
    private static final TestPos CHAMBER = new TestPos(1, 0, 0);
    private static final TestPos CELL_REGION = new TestPos(4, 0, 0);
    private static final int BOOT_TICKS = 40;
    // Longer than the interval between bounds checks
    private static final int SETTLE_TICKS = 20;

    // The smallest cell a player fits in has no room to spare at the ceiling
    @GameTest(timeoutTicks = 160)
    public static void escapingPlayerReturnsToLinkedChamber(GameTestHelper helper) {
        TileSpatialLinkChamber chamber = placePoweredChamber(helper);
        ItemStack cell = createCell(helper, 2);
        FakePlayer player = spawnPlayer(helper, "spatial_linked");

        helper.startSequence().thenIdle(BOOT_TICKS).thenExecute(() -> {
            chamber.setInventorySlotContents(0, cell);
            chamber.teleportInside(player);
            helper.assertSame(cellWorld(cell), player.worldObj, "Player enters the cell");
        }).thenIdle(SETTLE_TICKS).thenExecute(() -> {
            helper.assertSame(cellWorld(cell), player.worldObj, "Player inside the cell is left alone");
            escape(player);
        }).thenIdle(SETTLE_TICKS).thenExecute(() -> {
            helper.assertSame(helper.getWorld(), player.worldObj, "Escaped player leaves the storage dimension");
            helper.assertEquals(chamber.xCoord, MathHelper.floor_double(player.posX), "Player is above the chamber");
            helper.assertEquals(chamber.zCoord, MathHelper.floor_double(player.posZ), "Player is above the chamber");
            assertUnobstructed(helper, player);
        }).thenSucceed();
    }

    @GameTest(timeoutTicks = 160)
    public static void escapingPlayerReturnsToOverworldWithoutChamber(GameTestHelper helper) {
        TileSpatialLinkChamber chamber = placePoweredChamber(helper);
        ItemStack cell = createCell(helper, 3);
        FakePlayer player = spawnPlayer(helper, "spatial_unlinked");

        helper.startSequence().thenIdle(BOOT_TICKS).thenExecute(() -> {
            chamber.setInventorySlotContents(0, cell);
            chamber.teleportInside(player);
            helper.assertSame(cellWorld(cell), player.worldObj, "Player enters the cell");
            chamber.setInventorySlotContents(0, null);
            escape(player);
        }).thenIdle(SETTLE_TICKS).thenExecute(() -> {
            helper.assertEquals(0, player.worldObj.provider.dimensionId, "Escaped player returns to the Overworld");
            assertUnobstructed(helper, player);
        }).thenSucceed();
    }

    @GameTest(timeoutTicks = 160)
    public static void offlineChamberRefusesEntryToRemovedCell(GameTestHelper helper) {
        TileSpatialLinkChamber chamber = placePoweredChamber(helper);
        ItemStack cell = createCell(helper, 3);
        FakePlayer player = spawnPlayer(helper, "spatial_offline");

        helper.startSequence().thenIdle(BOOT_TICKS).thenExecute(() -> {
            chamber.setInventorySlotContents(0, cell);
            helper.assertTrue(chamber.hasBoundStorage(), "Powered chamber binds the cell");
            helper.destroyBlock(POWER);
        }).thenIdle(SETTLE_TICKS).thenExecute(() -> {
            chamber.setInventorySlotContents(0, null);
            chamber.teleportInside(player);
            helper.assertSame(helper.getWorld(), player.worldObj, "Player does not enter a removed cell");
        }).thenSucceed();
    }

    private static TileSpatialLinkChamber placePoweredChamber(GameTestHelper helper) {
        IBlocks blocks = AEApi.instance().definitions().blocks();
        helper.setBlock(POWER, blocks.energyCellCreative().maybeBlock().get());
        helper.setBlock(CHAMBER, blocks.spatialLinkChamber().maybeBlock().get());
        return helper.assertTileEntityPresent(TileSpatialLinkChamber.class, CHAMBER);
    }

    private static ItemStack createCell(GameTestHelper helper, int size) {
        ItemStack cell = AEApi.instance().definitions().items().spatialCell16().maybeStack(1).get();
        TestPos min = helper.absolute(CELL_REGION);
        int span = size + 1;
        boolean stored = ((ISpatialStorageCell) cell.getItem()).doSpatialTransition(
                cell,
                helper.getWorld(),
                new WorldCoord(min.x(), min.y(), min.z()),
                new WorldCoord(min.x() + span, min.y() + span, min.z() + span),
                true).success;
        helper.assertTrue(stored, "Spatial transfer creates the cell");
        return cell;
    }

    private static World cellWorld(ItemStack cell) {
        return ((ISpatialStorageCell) cell.getItem()).getWorld(cell);
    }

    private static void escape(FakePlayer player) {
        player.setPosition(player.posX, player.posY + 50, player.posZ);
    }

    private static void assertUnobstructed(GameTestHelper helper, FakePlayer player) {
        helper.assertTrue(
                player.worldObj.getCollidingBoundingBoxes(player, player.boundingBox).isEmpty(),
                "Player is not stuck in blocks");
    }

    private static FakePlayer spawnPlayer(GameTestHelper helper, String name) {
        FakePlayer player = helper.spawnFakePlayer(name);
        // Changing dimensions sends packets, fake players have no connection to receive them
        NetworkManager connection = new NetworkManager(false);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        new NetHandlerPlayServer(MinecraftServer.getServer(), connection, player);
        // Horizon-QA only ticks the Overworld. Run the bounds check without firing a synthetic world tick.
        helper.onEachTick("check spatial cell bounds", () -> {
            if (player.worldObj.provider instanceof StorageWorldProvider storage) {
                storage.checkPlayers();
            }
        });
        helper.afterTest(() -> {
            WorldServer world = (WorldServer) player.worldObj;
            world.getPlayerManager().removePlayer(player);
            world.removePlayerEntityDangerously(player);
            channel.finish();
            player.playerNetServerHandler = null;
        });
        return player;
    }
}
