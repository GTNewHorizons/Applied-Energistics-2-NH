package appeng.core.sync.packets;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEStack;
import appeng.container.implementations.ContainerCraftAmount;
import appeng.container.implementations.ContainerCraftConfirm;
import appeng.core.features.registries.WirelessRegistry;
import appeng.core.localization.PlayerMessages;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import appeng.util.Platform;
import appeng.util.PlayerInventoryUtil;
import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntObjectPair;

public class PacketWirelessCrafting extends AppEngPacket {

    private final int windowId;
    private final int slot;
    private final String link;
    private final IAEStack<?> target;

    public PacketWirelessCrafting(ByteBuf data) {
        this.windowId = data.readInt();
        this.slot = data.readInt();
        this.link = ByteBufUtils.readUTF8String(data);
        this.target = Platform.readStackByte(data);
    }

    public PacketWirelessCrafting(int windowId, IntObjectPair<ItemStack> terminal, IAEStack<?> target) {
        this.windowId = windowId;
        this.slot = terminal.firstInt();
        this.link = getLink(terminal.second());
        this.target = target;
        final ByteBuf data = Unpooled.buffer();
        data.writeInt(getPacketID());
        data.writeInt(windowId);
        data.writeInt(slot);
        ByteBufUtils.writeUTF8String(data, link);
        Platform.writeStackByte(target, data);
        configureWrite(data);
    }

    private static String getLink(ItemStack stack) {
        return AEApi.instance().registries().wireless().getWirelessTerminalHandler(stack).getEncryptionKey(stack);
    }

    public static boolean canRequest(Container container) {
        return !(container instanceof ContainerCraftAmount || container instanceof ContainerCraftConfirm);
    }

    @Override
    public void serverPacketData(INetworkInfo network, AppEngPacket packet, EntityPlayer player) {
        if (target == null || player.isDead
                || player.openContainer.windowId != windowId
                || player.inventory.getItemStack() != null
                || !canRequest(player.openContainer))
            return;

        final var terminal = PlayerInventoryUtil.findWirelessCraftingTerminal(player);
        // Reject stale clicks if the terminal moved or was linked to a different network.
        if (terminal == null || terminal.firstInt() != slot || !link.equals(getLink(terminal.second()))) return;
        final var grid = WirelessRegistry.getCraftingGrid(terminal.second(), player);
        if (grid == null) return;

        final IStorageGrid storage = grid.getCache(IStorageGrid.class);
        final IMEMonitor monitor = storage.getMEMonitor(target.getStackType());
        final IAEStack<?> entry = monitor == null ? null : monitor.getStorageList().findPrecise(target);
        if (entry == null || !entry.isCraftable()) {
            player.addChatMessage(PlayerMessages.NotCraftable.toChat());
            return;
        }
        ContainerCraftAmount.openWireless(player, terminal.second(), slot, entry.copy());
    }
}
