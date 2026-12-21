package appeng.integration.modules.waila.part;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.parts.IPart;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStackType;
import appeng.core.localization.WailaText;
import appeng.parts.automation.PartSharedItemBus;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;

public class IOBusWailaDataProvider extends BasePartWailaDataProvider {

    @Override
    public List<String> getWailaBody(IPart part, List<String> currentToolTip, IWailaDataAccessor accessor,
            IWailaConfigHandler config) {
        if (accessor.getNBTData().hasKey("BusSpeed")) {
            int amount = accessor.getNBTData().getInteger("BusSpeed");
            final IAEStackType<?> type = AEStackTypeRegistry.getType(accessor.getNBTData().getString("StackType"));
            final String unit = type == null ? "" : type.getDisplayUnit();
            currentToolTip.add(
                    StatCollector.translateToLocalFormatted(
                            WailaText.IOBusSpeed
                                    .getLocal(EnumChatFormatting.GRAY, NumberFormatUtil.formatNumber(amount), unit)));
        }
        return currentToolTip;
    }

    @Override
    public NBTTagCompound getNBTData(EntityPlayerMP player, IPart part, TileEntity te, NBTTagCompound tag, World world,
            int x, int y, int z) {
        if (part instanceof PartSharedItemBus<?>bus) {
            tag.setInteger("BusSpeed", bus.calculateAmountToSend() / 5);
            tag.setString("StackType", bus.getStackType().getId());
        }
        return tag;
    }
}
