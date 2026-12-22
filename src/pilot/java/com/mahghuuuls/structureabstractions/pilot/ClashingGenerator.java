package com.mahghuuuls.structureabstractions.pilot;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;

/**
 * Test only: stands in for another mod's world generator that writes into a finished structure.
 * The ruin's loot handler names every fourth ruin (by placement id) as a target; in the same
 * population step, after the library built it, this generator replaces three floor blocks under
 * the target's chest with gold blocks. It also turns each glowstone block of the columns the step
 * wrote into gold; the overworld has none of its own, so this hits every part of a big test
 * structure that has some in its floor, right after the part is built. Registered only when the
 * pilot is asked to.
 */
final class ClashingGenerator implements IWorldGenerator {

    /** Each target: the world it is in and its chest. */
    private static final List<Object[]> TARGETS = new ArrayList<>();

    /** Names a ruin's loot chest as a target when its placement id is a multiple of four. */
    static void consider(World world, long placementId, BlockPos chest) {
        if (placementId % 4 == 0) {
            TARGETS.add(new Object[] {world, chest.toImmutable()});
        }
    }

    static void reset() {
        TARGETS.clear();
    }

    @Override
    public void generate(Random random, int chunkX, int chunkZ, World world, IChunkGenerator chunkGenerator, IChunkProvider chunkProvider) {
        if (world.isRemote) {
            return;
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int cell = 0; cell < 256 * 256; cell++) {
            at.setPos((chunkX << 4) + 8 + (cell & 15), cell >> 8, (chunkZ << 4) + 8 + (cell >> 4 & 15));
            if (world.getBlockState(at).getBlock() == Blocks.GLOWSTONE) {
                world.setBlockState(at, Blocks.GOLD_BLOCK.getDefaultState(), 2);
            }
        }
        for (Iterator<Object[]> it = TARGETS.iterator(); it.hasNext(); ) {
            Object[] target = it.next();
            BlockPos chest = (BlockPos) target[1];
            // Only a ruin this same population step built: in this world and this chunk's area.
            int fromX = (chunkX << 4) + 8;
            int fromZ = (chunkZ << 4) + 8;
            if (target[0] != world || chest.getX() < fromX || chest.getX() > fromX + 15 || chest.getZ() < fromZ || chest.getZ() > fromZ + 15) {
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                BlockPos floor = chest.add(dx, -1, 0);
                if (world.isBlockLoaded(floor)) {
                    world.setBlockState(floor, Blocks.GOLD_BLOCK.getDefaultState(), 2);
                }
            }
        }
        // A target is for the population step that built it; any other (a test placement's) is dropped.
        TARGETS.clear();
    }
}
