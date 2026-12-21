package com.glodblock.github.crossmod.waila;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fluids.FluidStack;

import com.glodblock.github.util.NameConst;
import com.glodblock.github.util.Util;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.storage.data.IAEStack;

public class Tooltip {

    public static String fluidFormat(String name, long amount) {
        return name + ": " + NumberFormatUtil.formatFluid(amount);
    }

    public static String tankWithFluidFormat(String fluidName, long amount, long capacity) {
        return fluidName + ": " + NumberFormatUtil.formatFluid(amount) + " / " + NumberFormatUtil.formatFluid(capacity);
    }

    public static String tankEmptyFormat(long capacity) {
        return NumberFormatUtil.formatFluid(0) + " / " + NumberFormatUtil.formatFluid(capacity);
    }

    public static String tileFluidInterfaceFormat(String name, int amount, int face) {
        return I18n.format(NameConst.GUI_FLUID_INTERFACE + "." + face) + " "
                + name
                + ": "
                + NumberFormatUtil.formatFluid(amount);
    }

    public static String tileLevelMaintainerFormat(IAEStack<?> stack, long quantity, long batch, boolean isEnable) {
        return String.format(
                "%s: %s / %s %s",
                stack.getDisplayName(),
                stack.isFluid() ? NumberFormatUtil.formatFluid(quantity) : NumberFormatUtil.formatNumber(quantity),
                stack.isFluid() ? NumberFormatUtil.formatFluid(batch) : NumberFormatUtil.formatNumber(batch),
                isEnable ? I18n.format(NameConst.WAILA_ENABLE) : I18n.format(NameConst.WAILA_DISABLE));
    }

    public static String partFluidTerminalFluidFormat(FluidStack fs) {
        int fid = Util.getFluidID(fs.getFluid());
        if (fid == -1) {
            return fs.getLocalizedName();
        } else if (Minecraft.getMinecraft().gameSettings.advancedItemTooltips) {
            return String.format("%s (#%s) %s", fs.getLocalizedName(), fid, fid);
        } else {
            return String.format("%s %s", fs.getLocalizedName(), fid);
        }
    }
}
