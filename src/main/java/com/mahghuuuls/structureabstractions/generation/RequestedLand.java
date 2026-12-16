package com.mahghuuuls.structureabstractions.generation;

import java.util.Collection;
import java.util.Collections;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * What only a mod's request asks about its spot, because it can come long after the land was
 * made: whether players have seen it, and whether something stands there that no rule knows.
 * Asked of loaded chunks only. A test can stand in for the world.
 */
interface RequestedLand {

    /** True when a player has the chunk in view now or had it at an earlier time. */
    boolean visited(int chunkX, int chunkZ);

    /** A block with saved data of its own inside the space, with its position, or null when there is none. */
    @Nullable
    String blockWithData(VolumeSet space);

    static RequestedLand of(World world, VisitedLand visited) {
        return new RequestedLand() {
            @Override
            public boolean visited(int chunkX, int chunkZ) {
                return visited.visited(world, chunkX, chunkZ);
            }

            @Override
            public String blockWithData(VolumeSet space) {
                Box around = space.bounds();
                for (int cx = around.minX() >> 4; cx <= around.maxX() >> 4; cx++) {
                    for (int cz = around.minZ() >> 4; cz <= around.maxZ() >> 4; cz++) {
                        Chunk chunk = LoadedChunks.get(world, cx, cz);
                        // The game keeps a list of these blocks for each chunk, so none is searched.
                        Collection<TileEntity> all = chunk == null ? Collections.<TileEntity>emptyList() : chunk.getTileEntityMap().values();
                        for (TileEntity data : all) {
                            BlockPos at = data.getPos();
                            if (!data.isInvalid() && space.contains(at.getX(), at.getY(), at.getZ())) {
                                return chunk.getBlockState(at).getBlock().getRegistryName() + " at " + at.getX() + " " + at.getY() + " " + at.getZ();
                            }
                        }
                    }
                }
                return null;
            }
        };
    }
}
