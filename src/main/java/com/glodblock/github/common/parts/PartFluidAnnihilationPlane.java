package com.glodblock.github.common.parts;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;

import com.glodblock.github.client.textures.FCPartsTexture;
import com.glodblock.github.util.Util;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.util.DimensionalCoord;
import appeng.me.GridAccessException;
import appeng.parts.automation.PartBaseAnnihilationPlane;
import appeng.util.Platform;

public class PartFluidAnnihilationPlane extends PartBaseAnnihilationPlane {

    public PartFluidAnnihilationPlane(ItemStack is) {
        super(is);
    }

    @Override
    public void onNeighborChanged() {
        final DimensionalCoord self = this.getLocation();
        final IMEMonitor<IAEFluidStack> monitor;
        final IEnergyGrid power;

        try {
            monitor = this.getProxy().getStorage().getFluidInventory();
            power = this.getProxy().getEnergy();
        } catch (GridAccessException ignored) {
            return;
        }

        if (monitor == null || power == null) return;
        final World world = this.tile.getWorldObj();
        final ForgeDirection side = getSide();
        final int x = self.x + side.offsetX;
        final int y = self.y + side.offsetY;
        final int z = self.z + side.offsetZ;
        final Block fluidBlock = world.getBlock(x, y, z);

        final IAEFluidStack toInject;
        if (fluidBlock instanceof IFluidBlock block) {
            toInject = Util.FluidUtil.createAEFluidStack(block.drain(world, x, y, z, false));
        } else if (world.getBlockMetadata(x, y, z) != 0) {
            return;
        } else if (fluidBlock == Blocks.flowing_water || fluidBlock == Blocks.water) {
            toInject = Util.FluidUtil.createAEFluidStack(FluidRegistry.WATER);
        } else if (fluidBlock == Blocks.flowing_lava || fluidBlock == Blocks.lava) {
            toInject = Util.FluidUtil.createAEFluidStack(FluidRegistry.LAVA);
        } else {
            return;
        }
        if (toInject == null) return;

        final BaseActionSource src = new MachineSource(this);
        if (Platform.poweredInsert(power, monitor, toInject, src, Actionable.SIMULATE) != null) return;

        if (fluidBlock instanceof IFluidBlock block) {
            // The block removes itself and decides what it really gives
            final IAEFluidStack drained = Util.FluidUtil.createAEFluidStack(block.drain(world, x, y, z, true));
            if (drained != null) Platform.poweredInsert(power, monitor, drained, src, Actionable.MODULATE);
            return;
        }

        // Storing the fluid and updating the neighbors can both wake other planes: remove the block first, notify last
        world.setBlock(x, y, z, Blocks.air, 0, 2);
        Platform.poweredInsert(power, monitor, toInject, src, Actionable.MODULATE);
        world.notifyBlockChange(x, y, z, fluidBlock);
    }

    @Override
    public IIcon getActiveIcon() {
        return FCPartsTexture.PartFluidAnnihilationPlaneOn.getIcon();
    }
}
