package appeng.test.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.UUID;

import net.minecraft.util.Vec3;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.EnumHelper;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.jupiter.api.Test;

import com.mojang.authlib.GameProfile;

import appeng.core.sync.network.AppEngServerPacketHandler;
import appeng.core.sync.packets.PacketPartInteraction;
import appeng.core.sync.packets.PacketSwitchGuis;
import appeng.core.sync.packets.PacketValueConfig;
import appeng.util.Platform;
import io.netty.buffer.ByteBuf;

public class SpectatorPacketFunctionalTest {

    // Same as the one Et Futurum Requiem adds
    private static final GameType SPECTATOR = EnumHelper.addEnum(
            GameType.class,
            "AE2_TEST_SPECTATOR",
            new Class<?>[] { int.class, String.class },
            new Object[] { 3, "spectator" });

    @Test
    void serverIgnoresChangesFromSpectators() throws IOException {
        final FakePlayer player = new FakePlayer(
                DimensionManager.getWorld(0),
                new GameProfile(UUID.randomUUID(), "ae2_spectator"));

        player.theItemInWorldManager.setGameType(SPECTATOR);
        assertTrue(Platform.isSpectator(player));
        sendSettingChange(player);
        assertTrue(player.getEntityData().hasNoTags());

        player.theItemInWorldManager.setGameType(GameType.SURVIVAL);
        assertFalse(Platform.isSpectator(player));
        sendSettingChange(player);
        assertFalse(player.getEntityData().hasNoTags());
    }

    @Test
    void spectatorsMayOnlyBrowse() throws IOException {
        assertTrue(new PacketSwitchGuis().isAllowedForSpectators());
        assertTrue(new PacketValueConfig("CPUTable.Cpu.Set", "0").isAllowedForSpectators());
        assertFalse(new PacketValueConfig("Terminal.Start", "").isAllowedForSpectators());
        assertTrue(partInteraction(false).isAllowedForSpectators());
        assertFalse(partInteraction(true).isAllowedForSpectators());
    }

    private static void sendSettingChange(final FakePlayer player) throws IOException {
        final PacketValueConfig packet = new PacketValueConfig(PacketValueConfig.MEMORY_CARD_COPY_PATTERNS, "true");
        new AppEngServerPacketHandler().onPacketData(null, packet.getProxy(), player);
    }

    private static PacketPartInteraction partInteraction(final boolean isWrench) {
        final Vec3 hitVec = Vec3.createVectorHelper(0, 0, 0);
        final ByteBuf data = new PacketPartInteraction(0, 0, 0, ForgeDirection.UP, true, isWrench, hitVec).getProxy()
                .payload();
        data.readInt(); // packet id
        return new PacketPartInteraction(data);
    }
}
