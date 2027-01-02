package com.glodblock.github.common.parts;

import static appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidContainerRegistry;

import com.glodblock.github.client.textures.FCPartsTexture;

import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.stacks.AEFluidKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.DimensionalCoord;
import appeng.me.GridAccessException;
import appeng.parts.automation.PartBaseFormationPlane;

public class PartFluidFormationPlane extends PartBaseFormationPlane implements IGridTickable {

    public PartFluidFormationPlane(ItemStack is) {
        super(is);
    }

    @Override
    public TickingRequest getTickingRequest(IGridNode iGridNode) {
        return new TickingRequest(2, 120, false, true);
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode iGridNode, int ing) {
        return this.doWork() ? TickRateModulation.SLEEP : TickRateModulation.SAME;

    }

    @Override
    public void onNeighborChanged() {
        final TileEntity te = this.getHost().getTile();
        final World w = te.getWorldObj();
        if (w == null) return;
        final ForgeDirection side = this.getSide();

        final int x = te.xCoord + side.offsetX;
        final int y = te.yCoord + side.offsetY;
        final int z = te.zCoord + side.offsetZ;

        final Block worldBlock = w.getBlock(x, y, z);
        this.blocked = worldBlock != null && worldBlock != Blocks.air;

        if (!this.blocked) {
            try {
                this.getProxy().getTick().alertDevice(this.getProxy().getNode());
            } catch (GridAccessException ignored) {}
        }
    }

    @Override
    protected void updateHandler() {
        if (this.getProxy().isReady()) {
            this.onNeighborChanged();
        }
    }

    public boolean doWork() {
        if (this.blocked) return true;

        final DimensionalCoord self = this.getLocation();
        final int x = self.x + side.offsetX;
        final int y = self.y + side.offsetY;
        final int z = self.z + side.offsetZ;

        final World world = this.tile.getWorldObj();
        final Block worldBlock = world.getBlock(x, y, z);
        if (worldBlock != null && worldBlock != Blocks.air) return this.blocked = true;

        final MEStorage storage;
        final IEnergyGrid power;

        try {
            storage = this.getProxy().getStorage().getInventory();
            power = this.getProxy().getEnergy();
        } catch (GridAccessException ignored) {
            return true;
        }

        if (power == null) return true;

        final BaseActionSource src = new MachineSource(this);

        boolean stockOut = false;

        for (int i = 0; i < this.Config.getSizeInventory(); i++) {
            if (!(this.Config.getKey(i) instanceof AEFluidKey fluidKey)) continue;
            final Block fluidWorldBlock = fluidKey.getFluid().getBlock();
            if (fluidWorldBlock == null) continue;
            final long canDrain = StorageHelper.poweredExtract(
                    power,
                    storage,
                    fluidKey,
                    FluidContainerRegistry.BUCKET_VOLUME,
                    src,
                    Actionable.SIMULATE);
            if (canDrain < FluidContainerRegistry.BUCKET_VOLUME) {
                stockOut = true;
                continue;
            }
            final long drained = StorageHelper.poweredExtract(
                    power,
                    storage,
                    fluidKey,
                    FluidContainerRegistry.BUCKET_VOLUME,
                    src,
                    Actionable.MODULATE);
            if (drained < FluidContainerRegistry.BUCKET_VOLUME) {
                if (drained > 0) storage.insert(fluidKey, drained, Actionable.MODULATE, src);
                stockOut = true;
                continue;
            }
            world.setBlock(x, y, z, fluidWorldBlock);
            world.markBlockForUpdate(x, y, z);
            return true;
        }

        return !stockOut;
    }

    @Override
    public IAEStackType<?> getStackType() {
        return FLUID_STACK_TYPE;
    }

    @Override
    public boolean supportItemDrop() {
        return false;
    }

    @Override
    public boolean supportFuzzy() {
        return false;
    }

    @Override
    public IIcon getActiveIcon() {
        return FCPartsTexture.PartFluidFormationPlaneOn.getIcon();
    }
}
