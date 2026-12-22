package com.mahghuuuls.structureabstractions.clash;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBush;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockReed;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraftforge.fluids.IFluidBlock;

/**
 * The fingerprint of a finished placement, one hash for each column of the blocks its build
 * placed, and the comparison of the world with it. A cell that already holds another block than
 * the build placed (a marker handler may replace its block) is left out. In a column whose hash
 * changed, each cell is compared with the block the build placed: only a change of block counts,
 * and not when it is a natural one. Works chunk by chunk, so a big placement needs no list of all
 * its blocks.
 */
final class ColumnFingerprints {

    /** The blocks of a chunk, by world position. */
    interface Cells {
        IBlockState at(int x, int y, int z);
    }

    /** The chunks that can be read, or null for one that is not loaded. */
    interface Chunks {
        @Nullable
        Cells in(int chunkX, int chunkZ);
    }

    /** What a comparison found, in columns. */
    static final class Changes {
        /** Columns with a counted change, and the first of them in the record's order. */
        int clashes;
        int firstClash = Integer.MAX_VALUE;
        /** Columns with natural changes only. */
        int natural;
    }

    private ColumnFingerprints() {
    }

    /**
     * The fingerprint of what the world holds now, or null when there is nothing to watch. A column
     * in a chunk that is not loaded (a far part of a large placement) is not read, and so not watched.
     */
    @Nullable
    static ClashRecord take(ChunkBlocks.Source blocks, Chunks world) {
        TreeMap<Long, Integer> hashes = new TreeMap<>();
        List<Integer> excluded = new ArrayList<>();
        int[] chunks = ClashRules.touchedChunks(blocks.columns());
        for (int cx = chunks[0]; cx <= chunks[1]; cx++) {
            for (int cz = chunks[2]; cz <= chunks[3]; cz++) {
                Cells chunk = world.in(cx, cz);
                if (chunk != null) {
                    take(chunk, blocks.in(cx, cz), hashes, excluded);
                }
            }
        }
        if (hashes.isEmpty()) {
            return null;
        }
        int[] columns = new int[hashes.size() * 2];
        int[] values = new int[hashes.size()];
        int i = 0;
        for (Map.Entry<Long, Integer> e : hashes.entrySet()) {
            columns[2 * i] = (int) (e.getKey() >> 32);
            columns[2 * i + 1] = (int) (long) e.getKey();
            values[i++] = e.getValue();
        }
        return ClashRecord.watching(columns, values, excluded.stream().mapToInt(Integer::intValue).toArray());
    }

    /** Adds one chunk's hashes, and the cells left out of the columns that got one. */
    private static void take(Cells chunk, ChunkBlocks placed, Map<Long, Integer> hashes, List<Integer> excluded) {
        List<int[]> others = new ArrayList<>();
        placed.forEach((x, y, z, was) -> {
            IBlockState now = chunk.at(x, y, z);
            if (now.getBlock() == was.getBlock()) {
                int before = hashes.getOrDefault(column(x, z), ClashRules.EMPTY);
                hashes.put(column(x, z), ClashRules.mix(before, y, Block.getStateId(now)));
            } else {
                others.add(new int[] {x, y, z});
            }
        });
        for (int[] cell : others) {
            if (hashes.containsKey(column(cell[0], cell[2]))) {
                for (int c : cell) {
                    excluded.add(c);
                }
            }
        }
    }

    /** What changed in the watched columns; the chunks they lie in must be loaded. */
    static Changes compare(ClashRecord record, ChunkBlocks.Source blocks, Chunks world) {
        Map<Long, List<Integer>> byChunk = new LinkedHashMap<>();
        for (int i = 0; i < record.columnCount(); i++) {
            byChunk.computeIfAbsent(column(record.columnX(i) >> 4, record.columnZ(i) >> 4), k -> new ArrayList<>()).add(i);
        }
        Changes changes = new Changes();
        for (List<Integer> columns : byChunk.values()) {
            int cx = record.columnX(columns.get(0)) >> 4;
            int cz = record.columnZ(columns.get(0)) >> 4;
            Cells chunk = world.in(cx, cz);
            ChunkBlocks placed = blocks.in(cx, cz);
            for (int e = 0; e < record.excludedCount(); e++) {
                if (record.excluded(e, 0) >> 4 == cx && record.excluded(e, 2) >> 4 == cz) {
                    placed.remove(record.excluded(e, 0), record.excluded(e, 1), record.excluded(e, 2));
                }
            }
            for (int i : columns) {
                compare(chunk, placed, record, i, changes);
            }
        }
        return changes;
    }

    private static void compare(Cells chunk, ChunkBlocks placed, ClashRecord record, int i, Changes changes) {
        int x = record.columnX(i);
        int z = record.columnZ(i);
        int hash = ClashRules.EMPTY;
        boolean any = false;
        boolean clash = false;
        for (int y = 0; y < ChunkBlocks.HEIGHT; y++) {
            IBlockState was = placed.get(x, y, z);
            if (was != null) {
                IBlockState now = chunk.at(x, y, z);
                any = true;
                hash = ClashRules.mix(hash, y, Block.getStateId(now));
                clash |= was.getBlock() != now.getBlock() && !ClashRules.natural(kind(was), kind(now));
            }
        }
        if (!any || hash == record.hash(i)) {
            return;
        }
        if (clash) {
            changes.clashes++;
            changes.firstClash = Math.min(changes.firstClash, i);
        } else {
            changes.natural++;
        }
    }

    /** What a block is for the natural-change filter. */
    @SuppressWarnings("deprecation")
    static ClashRules.Kind kind(IBlockState state) {
        Block block = state.getBlock();
        Material material = state.getMaterial();
        if (material == Material.AIR) {
            return ClashRules.Kind.AIR;
        }
        if (material.isLiquid() || block instanceof IFluidBlock) {
            return ClashRules.Kind.FLUID;
        }
        if (block instanceof BlockFalling) {
            return ClashRules.Kind.FALLING;
        }
        if (block instanceof BlockLeaves || material == Material.LEAVES) {
            return ClashRules.Kind.LEAVES;
        }
        if (block == Blocks.SNOW_LAYER) {
            return ClashRules.Kind.SNOW_LAYER;
        }
        if (block instanceof BlockBush || block instanceof BlockVine || block instanceof BlockReed || block instanceof BlockCactus) {
            return ClashRules.Kind.PLANT;
        }
        if (block == Blocks.GRASS || block == Blocks.DIRT || block == Blocks.MYCELIUM || block == Blocks.FARMLAND || block == Blocks.GRASS_PATH) {
            return ClashRules.Kind.SOIL;
        }
        return ClashRules.Kind.OTHER;
    }

    private static long column(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }
}
