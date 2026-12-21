package appeng.integration.modules.waila.part;

import static appeng.parts.misc.PartPatternRepeater.NBT_MODE;
import static appeng.parts.misc.PartPatternRepeater.NBT_ROUTE_OUTPUT;
import static appeng.parts.misc.PartPatternRepeater.NBT_WAITING_STACKS;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.parts.IPart;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.core.localization.WailaText;
import appeng.parts.misc.PartPatternRepeater;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;

public class PartPatternRepeaterDataProvider extends BasePartWailaDataProvider {

    @Override
    public List<String> getWailaBody(IPart part, List<String> currentToolTip, IWailaDataAccessor accessor,
            IWailaConfigHandler config) {
        if (part instanceof PartPatternRepeater) {
            if (accessor.getNBTData().hasKey(NBT_MODE)) {
                currentToolTip.add(
                        accessor.getNBTData().getBoolean(NBT_MODE) ? WailaText.Provider.getLocal()
                                : WailaText.Accessor.getLocal());
                currentToolTip.add(
                        accessor.getNBTData().getBoolean(NBT_ROUTE_OUTPUT) ? WailaText.RouteOutputTrue.getLocal()
                                : WailaText.RouteOutputFalse.getLocal());

                if (accessor.getNBTData().hasKey(NBT_WAITING_STACKS)) {
                    currentToolTip.add(WailaText.Waiting.getLocal());
                    NBTTagList stackList = accessor.getNBTData().getTagList(NBT_WAITING_STACKS, NBT.TAG_COMPOUND);
                    for (int index = 0; index < stackList.tagCount(); index++) {
                        final IAEStack<?> stack = IAEStack.fromNBTGeneric(stackList.getCompoundTagAt(index));
                        if (stack == null) continue;
                        final String amount = stack.isFluid() ? NumberFormatUtil.formatFluid(stack.getStackSize())
                                : NumberFormatUtil.formatNumber(stack.getStackSize()) + "x";
                        currentToolTip.add("> " + amount + " " + stack.getDisplayName());
                    }
                }
            }
        }

        return currentToolTip;
    }

    @Override
    public NBTTagCompound getNBTData(EntityPlayerMP player, IPart part, TileEntity te, NBTTagCompound tag, World world,
            int x, int y, int z) {
        if (part instanceof PartPatternRepeater ppr) {
            // Raw values only, the client translates and formats them
            tag.setBoolean(NBT_MODE, ppr.isProvider());
            tag.setBoolean(NBT_ROUTE_OUTPUT, ppr.isRouteOutput());

            IItemList<IAEStack<?>> waitingStacks = ppr.getWaitingStacks();
            if (!waitingStacks.isEmpty()) {
                NBTTagList stackList = new NBTTagList();

                for (IAEStack<?> stack : waitingStacks) {
                    stackList.appendTag(stack.toNBTGeneric());
                }

                tag.setTag(NBT_WAITING_STACKS, stackList);
            }
        }
        return tag;
    }
}
