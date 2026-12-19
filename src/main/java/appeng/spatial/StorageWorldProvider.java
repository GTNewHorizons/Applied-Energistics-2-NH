/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.spatial;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManagerHell;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.client.IRenderHandler;

import org.jspecify.annotations.Nullable;

import appeng.api.util.WorldCoord;
import appeng.client.render.SpatialSkyRender;
import appeng.core.AppEng;
import appeng.core.Registration;
import appeng.core.worlddata.WorldData;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class StorageWorldProvider extends WorldProvider {

    private static final double BLOCK_CENTER_OFFSET = 0.5;

    private @Nullable WorldCoord storedSize;

    public StorageWorldProvider() {
        this.hasNoSky = true;
    }

    public void teleportInside(EntityPlayerMP player) {
        WorldCoord size = getStoredSize();
        if (size == null) return;

        double x = StorageHelper.MIN_X + Math.min(1, size.x / 2.0);
        double y = StorageHelper.MIN_Y + (player.height + 1 <= size.y ? 1 : 0);
        double z = StorageHelper.MIN_Z + Math.min(1, size.z / 2.0);
        if (StorageHelper.containsPlayer(size, x, y, z, player.width, player.height)) {
            StorageHelper.getInstance().teleportEntity(player, new StorageHelper.TelDestination(worldObj, x, y, z));
        }
    }

    public void checkPlayers() {
        if (worldObj.playerEntities.isEmpty()) return;
        WorldCoord size = getStoredSize();
        if (size == null) return;

        // Transferring a player removes them from this world's list
        for (int i = worldObj.playerEntities.size() - 1; i >= 0; i--) {
            if (worldObj.playerEntities.get(i) instanceof EntityPlayerMP player && player.isEntityAlive()
                    && !StorageHelper.containsPlayer(
                            size,
                            player.posX,
                            player.boundingBox.minY,
                            player.posZ,
                            player.width,
                            player.height)) {
                ejectPlayer(player);
            }
        }
    }

    private @Nullable WorldCoord getStoredSize() {
        // AE2 fixes the cell size on the first spatial transfer
        if (storedSize == null) {
            WorldCoord size = WorldData.instance().dimensionData().getStoredSize(dimensionId);
            if (size.x <= 0 || size.y <= 0 || size.z <= 0) return null;
            storedSize = size;
        }
        return storedSize;
    }

    private void ejectPlayer(EntityPlayerMP player) {
        if (player.ridingEntity != null) player.mountEntity(null);
        if (player.riddenByEntity != null) player.riddenByEntity.mountEntity(null);
        player.motionX = player.motionY = player.motionZ = 0;
        player.velocityChanged = true;
        player.fallDistance = 0;

        SpatialEntangledRegistry.teleportPlayerOut(player, dimensionId);
        if (player.worldObj == worldObj) {
            World overworld = player.mcServer.worldServerForDimension(0);
            ChunkCoordinates spawn = overworld.getSpawnPoint();
            StorageHelper.getInstance().teleportEntity(
                    player,
                    new StorageHelper.TelDestination(
                            overworld,
                            spawn.posX + BLOCK_CENTER_OFFSET,
                            spawn.posY,
                            spawn.posZ + BLOCK_CENTER_OFFSET));
        }
    }

    @Override
    protected void registerWorldChunkManager() {
        final AppEng ae2internal = AppEng.instance();
        final Registration ae2registration = ae2internal.getRegistration();
        final BiomeGenBase storageBiome = ae2registration.getStorageBiome();

        super.worldChunkMgr = new WorldChunkManagerHell(storageBiome, 0.0F);
    }

    @Override
    public IChunkProvider createChunkGenerator() {
        return new StorageChunkProvider(this.worldObj, 0);
    }

    @Override
    public float calculateCelestialAngle(final long par1, final float par3) {
        return 0;
    }

    @Override
    public boolean isSurfaceWorld() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public float[] calcSunriseSunsetColors(final float celestialAngle, final float partialTicks) {
        return null;
    }

    @Override
    public Vec3 getFogColor(final float par1, final float par2) {
        return Vec3.createVectorHelper(0.07, 0.07, 0.07);
    }

    @Override
    public boolean canRespawnHere() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean isSkyColored() {
        return true;
    }

    @Override
    public boolean doesXZShowFog(final int par1, final int par2) {
        return false;
    }

    @Override
    public String getDimensionName() {
        return "Storage Cell";
    }

    @Override
    public IRenderHandler getSkyRenderer() {
        return SpatialSkyRender.getInstance();
    }

    @Override
    public boolean isDaytime() {
        return false;
    }

    @Override
    public Vec3 getSkyColor(final Entity cameraEntity, final float partialTicks) {
        return Vec3.createVectorHelper(0.07, 0.07, 0.07);
    }

    @Override
    public float getStarBrightness(final float par1) {
        return 0;
    }

    @Override
    public boolean canSnowAt(final int x, final int y, final int z, final boolean checkLight) {
        return false;
    }

    @Override
    public ChunkCoordinates getSpawnPoint() {
        return new ChunkCoordinates(0, 0, 0);
    }

    @Override
    public boolean isBlockHighHumidity(final int x, final int y, final int z) {
        return false;
    }

    @Override
    public boolean canDoLightning(final Chunk chunk) {
        return false;
    }
}
