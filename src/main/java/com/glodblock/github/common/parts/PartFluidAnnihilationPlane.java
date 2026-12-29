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

import org.jspecify.annotations.Nullable;

import com.glodblock.github.client.textures.FCPartsTexture;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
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
        final Block fluidBlock = world.getBlock(self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ);
        final int meta = world.getBlockMetadata(self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ);
        final BaseActionSource src = new MachineSource(this);

        if (fluidBlock instanceof IFluidBlock block) {
            final FluidStack drained = block
                    .drain(world, self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ, false);
            if (drained == null) return;
            if (!insertAll(power, storage, AEFluidKey.of(drained), drained.amount, src)) return;
            block.drain(world, self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ, true);
        } else if (meta == 0) {
            if (fluidBlock == Blocks.flowing_water || fluidBlock == Blocks.water) {
                if (!insertAll(power, storage, AEFluidKey.of(FluidRegistry.WATER), BUCKET_VOLUME, src)) return;
                world.setBlockToAir(self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ);
            } else if (fluidBlock == Blocks.flowing_lava || fluidBlock == Blocks.lava) {
                if (!insertAll(power, storage, AEFluidKey.of(FluidRegistry.LAVA), BUCKET_VOLUME, src)) return;
                world.setBlockToAir(self.x + side.offsetX, self.y + side.offsetY, self.z + side.offsetZ);
            }
        }
    }

    private static boolean insertAll(IEnergyGrid power, MEStorage storage, @Nullable AEKey key, long amount,
            BaseActionSource src) {
        if (key == null
                || StorageHelper.poweredInsert(power, storage, key, amount, src, Actionable.SIMULATE) < amount) {
            return false;
        }
        StorageHelper.poweredInsert(power, storage, key, amount, src, Actionable.MODULATE);
        return true;
    }

    @Override
    public IIcon getActiveIcon() {
        return FCPartsTexture.PartFluidAnnihilationPlaneOn.getIcon();
    }
}
