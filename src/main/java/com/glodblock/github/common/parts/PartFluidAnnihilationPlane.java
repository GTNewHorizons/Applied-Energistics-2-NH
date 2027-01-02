package com.glodblock.github.common.parts;

import static net.minecraftforge.fluids.FluidContainerRegistry.BUCKET_VOLUME;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidBlock;

import com.glodblock.github.client.textures.FCPartsTexture;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.util.DimensionalCoord;
import appeng.me.GridAccessException;
import appeng.parts.automation.PartBaseAnnihilationPlane;

public class PartFluidAnnihilationPlane extends PartBaseAnnihilationPlane {

    public PartFluidAnnihilationPlane(ItemStack is) {
        super(is);
    }

    @Override
    public void onNeighborChanged() {
        final DimensionalCoord self = this.getLocation();
        final MEStorage storage;
        final IEnergyGrid power;

        try {
            storage = this.getProxy().getStorage().getInventory();
            power = this.getProxy().getEnergy();
        } catch (GridAccessException ignored) {
            return;
        }

        if (power == null) return;
        final World world = this.tile.getWorldObj();
        final ForgeDirection side = getSide();
        final int x = self.x + side.offsetX;
        final int y = self.y + side.offsetY;
        final int z = self.z + side.offsetZ;
        final Block fluidBlock = world.getBlock(x, y, z);

        final FluidStack available;
        if (fluidBlock instanceof IFluidBlock block) {
            available = block.drain(world, x, y, z, false);
        } else if (world.getBlockMetadata(x, y, z) != 0) {
            return;
        } else if (fluidBlock == Blocks.flowing_water || fluidBlock == Blocks.water) {
            available = new FluidStack(FluidRegistry.WATER, BUCKET_VOLUME);
        } else if (fluidBlock == Blocks.flowing_lava || fluidBlock == Blocks.lava) {
            available = new FluidStack(FluidRegistry.LAVA, BUCKET_VOLUME);
        } else {
            return;
        }
        final AEFluidKey key = AEFluidKey.of(available);
        if (key == null) return;
        final long amount = available.amount;

        final BaseActionSource src = new MachineSource(this);
        if (StorageHelper.poweredInsert(power, storage, key, amount, src, Actionable.SIMULATE) < amount) return;

        if (fluidBlock instanceof IFluidBlock block) {
            // The block removes itself and decides what it really gives
            final FluidStack drained = block.drain(world, x, y, z, true);
            final AEFluidKey drainedKey = AEFluidKey.of(drained);
            if (drainedKey != null) {
                StorageHelper.poweredInsert(power, storage, drainedKey, drained.amount, src, Actionable.MODULATE);
            }
            return;
        }

        // Storing the fluid and updating the neighbors can both wake other planes: remove the block first, notify last
        world.setBlock(x, y, z, Blocks.air, 0, 2);
        StorageHelper.poweredInsert(power, storage, key, amount, src, Actionable.MODULATE);
        world.notifyBlockChange(x, y, z, fluidBlock);
    }

    @Override
    public IIcon getActiveIcon() {
        return FCPartsTexture.PartFluidAnnihilationPlaneOn.getIcon();
    }
}
