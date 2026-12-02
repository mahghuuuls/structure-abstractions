package com.mahghuuuls.structureabstractions.generation;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockHugeMushroom;
import net.minecraft.block.BlockLog;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.Chunk;

/**
 * The one place game blocks are sorted into the kinds of {@link ChunkSummary}. {@link WorldTerrain}
 * and the chunk summaries both use it, with {@link GroundRule}, so the planner and the checks
 * before each part read ground the same way.
 */
final class BlockKinds {

    private BlockKinds() {
    }

    static ChunkSummary.Kind of(IBlockState state) {
        Material material = state.getMaterial();
        if (material == Material.WATER) {
            return ChunkSummary.Kind.WATER;
        }
        if (material.isLiquid()) {
            // Lava and every other liquid, a modded one too: never ground and never allowed.
            return ChunkSummary.Kind.LAVA;
        }
        if (passedOver(state)) {
            return ChunkSummary.Kind.OPEN;
        }
        return state.getBlock() instanceof BlockFalling ? ChunkSummary.Kind.FALLING : ChunkSummary.Kind.SOLID;
    }

    /**
     * The kind of a block to the underground rule: as {@link #of}, except that a bone block,
     * cobblestone, mossy cobblestone and a spawner, which natural ground holds only in a fossil,
     * a dungeon or where lava met water, are open, so a fossil or a dungeon never counts as solid
     * ground around an underground placement.
     */
    static ChunkSummary.Kind underground(IBlockState state) {
        Block block = state.getBlock();
        return block == Blocks.BONE_BLOCK || block == Blocks.COBBLESTONE || block == Blocks.MOSSY_COBBLESTONE || block == Blocks.MOB_SPAWNER
                ? ChunkSummary.Kind.OPEN : of(state);
    }

    /** Blocks the ground rule passes over: air, fire and what grows or lies on the ground, huge mushrooms too. */
    private static boolean passedOver(IBlockState state) {
        Material material = state.getMaterial();
        return material == Material.AIR || material == Material.FIRE || material == Material.LEAVES || material == Material.PLANTS
                || material == Material.VINE || material == Material.SNOW || material == Material.WEB || material == Material.CACTUS
                || material == Material.GOURD || state.getBlock() instanceof BlockLog || state.getBlock() instanceof BlockHugeMushroom;
    }

    /** The summary of a chunk as it is now, with its height map. */
    static ChunkSummary summarize(Chunk chunk) {
        return ChunkSummary.of(chunk.x, chunk.z, (x, y, z) -> of(chunk.getBlockState(x, y, z)), chunk::getHeightValue);
    }
}
