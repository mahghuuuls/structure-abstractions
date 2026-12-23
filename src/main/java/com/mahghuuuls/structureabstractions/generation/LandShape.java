package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkPrimer;
import net.minecraft.world.gen.ChunkGeneratorOverworld;
import net.minecraft.world.gen.IChunkGenerator;

/**
 * The outline of land that the game's own overworld generator has not generated yet, from the
 * first two of its steps: the shape of the land with its sea, then the surface blocks of the
 * biomes. The steps left out, caves, ravines and the search for vanilla structures, only take
 * blocks away or change nothing. The game draws the depth of the surface from its own random
 * numbers, and a column without any loses its top block; so the generated land can be one block
 * higher than the outline, never more. Nothing is added to the world.
 */
final class LandShape {

    private LandShape() {
    }

    /** The outline, or null when the generator is not exactly the game's own: any other must make the whole chunk. */
    @Nullable
    static ChunkOutline outline(World world, IChunkGenerator generator, int chunkX, int chunkZ) {
        if (generator.getClass() != ChunkGeneratorOverworld.class) {
            return null;
        }
        ChunkGeneratorOverworld overworld = (ChunkGeneratorOverworld) generator;
        ChunkPrimer blocks = new ChunkPrimer();
        overworld.setBlocksInChunk(chunkX, chunkZ, blocks);
        Biome[] biomes = world.getBiomeProvider().getBiomes(null, chunkX * 16, chunkZ * 16, 16, 16);
        overworld.replaceBiomeBlocks(chunkX, chunkZ, blocks, biomes);
        int seaSurface = world.getSeaLevel() - 1;
        return ChunkOutline.of((x, y, z) -> BlockKinds.of(blocks.getBlockState(x, y, z)), ChunkSummary.HEIGHT - 1, seaSurface,
                (x, z) -> BlockKinds.waterOrIce(blocks.getBlockState(x, seaSurface, z)));
    }
}
