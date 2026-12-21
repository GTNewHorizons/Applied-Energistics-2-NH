package com.glodblock.github.inventory.gui;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.ForgeDirection;

import org.jspecify.annotations.Nullable;

import com.glodblock.github.inventory.IAEFluidTank;
import com.glodblock.github.util.NameConst;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.storage.data.IAEFluidStack;

public class TankMouseHandler implements MouseRegionManager.Handler {

    private final IAEFluidTank tank;
    private final int index;

    public TankMouseHandler(IAEFluidTank tank, int index) {
        this.tank = tank;
        this.index = index;
    }

    @Nullable
    @Override
    public List<String> getTooltip() {
        IAEFluidStack fluid = tank.getFluidInSlot(index);
        return Arrays.asList(
                fluid != null ? fluid.getFluidStack().getLocalizedName() : I18n.format(NameConst.TT_EMPTY),
                EnumChatFormatting.GRAY + NumberFormatUtil.formatFluid(fluid != null ? fluid.getStackSize() : 0L)
                        + " / "
                        + NumberFormatUtil.formatFluid(tank.getTankInfo(ForgeDirection.UNKNOWN)[index].capacity));
    }
}
