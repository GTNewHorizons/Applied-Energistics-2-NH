package appeng.integration.abstraction;

import net.minecraft.world.World;
import net.minecraftforge.common.util.BlockSnapshot;

import appeng.api.parts.IPartHost;

public interface ILiquidLogged {

    boolean shouldDeferPlacement(World world, int x, int y, int z);

    void finishPlacement(World world, BlockSnapshot replaced);

    boolean hasWater(World world, int x, int y, int z);

    /** Drops the stored fluid if the cable bus can no longer hold it; call after a facade is added. */
    void revalidate(IPartHost host);
}
