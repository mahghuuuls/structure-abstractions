package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockHugeMushroom;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockLog;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.chunk.Chunk;

/**
 * The one place game blocks are sorted into kinds: the {@link ChunkSummary} kinds, which {@link WorldTerrain} and the chunk
 * summaries both use with {@link GroundRule}, so the planner and the checks before each part read ground the same way;
 * and the tree wood, leaves and leaf decay states that the clear step and {@link CutTrees} use.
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
                || material == Material.GOURD || treeWood(state);
    }

    /** A log or a huge mushroom block: the wood of a tree or a huge mushroom, which the ground rule passes over. */
    static boolean treeWood(@Nullable IBlockState state) {
        return state != null && (state.getBlock() instanceof BlockLog || state.getBlock() instanceof BlockHugeMushroom);
    }

    /** A block that holds up a tree or a huge mushroom: ground to the ground rule, solid or falling. */
    static boolean ground(IBlockState state) {
        ChunkSummary.Kind kind = of(state);
        return kind == ChunkSummary.Kind.SOLID || kind == ChunkSummary.Kind.FALLING;
    }

    /**
     * A leaf block of any kind, as the game's leaf decay asks the block itself; the decay looks
     * for a log through these. {@code blocks} may be null for the game's own blocks.
     */
    static boolean leaves(IBlockState state, @Nullable IBlockAccess blocks, BlockPos pos) {
        return state.getBlock().isLeaves(state, blocks, pos);
    }

    /**
     * A block that keeps leaves from decaying, as the game's leaf decay asks the block itself: a
     * log, or a modded block that says so. {@code blocks} may be null for the game's own blocks.
     */
    static boolean keepsLeaves(IBlockState state, @Nullable IBlockAccess blocks, BlockPos pos) {
        return state.getBlock().canSustainLeaves(state, blocks, pos);
    }

    /** A leaf block the game generated: one that decays. Leaves a player placed do not. */
    static boolean generatedLeaves(IBlockState state) {
        return state.getBlock() instanceof BlockLeaves && state.getPropertyKeys().contains(BlockLeaves.DECAYABLE)
                && state.getValue(BlockLeaves.DECAYABLE);
    }

    /** True when the leaf carries the game's decay check. */
    static boolean decayChecked(IBlockState leaf) {
        return leaf.getPropertyKeys().contains(BlockLeaves.CHECK_DECAY) && leaf.getValue(BlockLeaves.CHECK_DECAY);
    }

    /** The leaf with the game's decay check set, as the game sets it next to a log that is removed. */
    static IBlockState withDecayCheck(IBlockState leaf) {
        return leaf.getPropertyKeys().contains(BlockLeaves.CHECK_DECAY) ? leaf.withProperty(BlockLeaves.CHECK_DECAY, true) : leaf;
    }

    /** Water, or ice, which counts as water on the surface of the sea and nowhere else. */
    static boolean waterOrIce(IBlockState state) {
        Material material = state.getMaterial();
        return material == Material.WATER || material == Material.ICE;
    }

    /** The highest y at which the chunk can hold a block. */
    static int top(Chunk chunk) {
        return chunk.getTopFilledSegment() + 15;
    }

    /** The summary of a chunk as it is now, with its height map and its water at the surface of the sea. */
    static ChunkSummary summarize(Chunk chunk, int seaSurface) {
        return ChunkSummary.of(chunk.x, chunk.z, (x, y, z) -> of(chunk.getBlockState(x, y, z)), chunk::getHeightValue,
                seaSurface, (x, z) -> waterOrIce(chunk.getBlockState(x, seaSurface, z)));
    }
}
