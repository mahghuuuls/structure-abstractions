package com.mahghuuuls.structureabstractions.generation;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.NibbleArray;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * Works out the heights of changed chunks, and the light of those chunks and one chunk around them,
 * once, from the blocks. Light reaches 15 blocks at most, so nothing further out can be wrong
 * because of the change. The rule is the game's own: a cell has the light it gives itself, or the
 * light of its brightest neighbour less what the cell takes away, at least 1; sky light is full
 * from the height of the column up. Light that comes from further out enters through the outermost
 * columns and those beside a chunk that is not loaded, which keep what they have. Such a chunk is neither read nor loaded.
 */
final class LightRepair {

    private static final int FULL = 15;
    /** The height of a column whose chunk is not loaded. */
    private static final int UNKNOWN = -1;

    private final World world;
    private final boolean sky;
    private final Collection<Long> changed;
    /** The area in chunks: its first chunk and how many on each axis; the chunks row by row along z, null for one not loaded. */
    private final int firstX;
    private final int firstZ;
    private final int chunksX;
    private final int chunksZ;
    private final Chunk[] chunks;
    /** The area in blocks; {@code high} covers the highest block and all light around it. A cell's index counts y first, then z, then x. */
    private final int wide;
    private final int deep;
    private final int high;
    private final byte[] opacity;

    static LightRepair of(World world, Collection<Long> changed) {
        return new LightRepair(world, changed);
    }

    private LightRepair(World world, Collection<Long> changed) {
        this.world = world;
        this.sky = world.provider.hasSkyLight();
        this.changed = changed;
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (long key : changed) {
            minX = Math.min(minX, x(key) - 1);
            maxX = Math.max(maxX, x(key) + 1);
            minZ = Math.min(minZ, z(key) - 1);
            maxZ = Math.max(maxZ, z(key) + 1);
        }
        this.firstX = minX;
        this.firstZ = minZ;
        this.chunksX = maxX - minX + 1;
        this.chunksZ = maxZ - minZ + 1;
        this.chunks = new Chunk[chunksX * chunksZ];
        int top = 0;
        for (int i = 0; i < chunks.length; i++) {
            chunks[i] = LoadedChunks.get(world, minX + i / chunksZ, minZ + i % chunksZ);
            if (chunks[i] != null) {
                top = Math.max(top, chunks[i].getTopFilledSegment());
            }
        }
        this.wide = chunksX * 16;
        this.deep = chunksZ * 16;
        this.high = Math.min(256, top + 32);
        this.opacity = new byte[wide * deep * high];
    }

    private static int x(long key) {
        return (int) key;
    }

    private static int z(long key) {
        return (int) (key >> 32);
    }

    private int column(int x, int z) {
        return (x * deep + z) * high;
    }

    private Chunk chunkAt(int x, int z) {
        return chunks[(x >> 4) * chunksZ + (z >> 4)];
    }

    /** Whether light can come into the column from where nothing is read: it is an outermost one, or beside a chunk that is not loaded. */
    private boolean open(int x, int z) {
        return x == 0 || z == 0 || x == wide - 1 || z == deep - 1 || chunkAt(x - 1, z) == null || chunkAt(x + 1, z) == null
                || chunkAt(x, z - 1) == null || chunkAt(x, z + 1) == null;
    }

    /** Does the work, and returns the sections whose light is another one now: a bit for each, by {@link ChunkPos#asLong}. */
    Map<Long, Integer> run() {
        // Working out the heights writes sky light too, so what was there is noted before.
        NibbleArray[][] skyBefore = new NibbleArray[chunks.length][16];
        for (long key : changed) {
            int i = (x(key) - firstX) * chunksZ + z(key) - firstZ;
            if (chunks[i] == null) {
                continue;
            }
            for (int s = 0; sky && s < 16; s++) {
                ExtendedBlockStorage section = chunks[i].getBlockStorageArray()[s];
                skyBefore[i][s] = section == Chunk.NULL_BLOCK_STORAGE ? null : new NibbleArray(section.getSkyLight().getData().clone());
            }
            // The game leaves the height of a column that has no block any more.
            Arrays.fill(chunks[i].getHeightMap(), 0);
            chunks[i].generateSkylightMap();
        }
        Spread blockLight = new Spread();
        Spread skyLight = sky ? new Spread() : null;
        int[] heights = new int[wide * deep];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < deep; z++) {
                heights[x * deep + z] = readColumn(x, z, blockLight, skyLight, pos);
            }
        }
        if (sky) {
            openSky(heights, skyLight);
            skyLight.run();
        }
        blockLight.run();
        Map<Long, Integer> other = new HashMap<>();
        for (int i = 0; i < chunks.length; i++) {
            if (chunks[i] != null) {
                int mask = store(chunks[i], i / chunksZ * 16, i % chunksZ * 16, blockLight.light, sky ? skyLight.light : null, skyBefore[i]);
                if (mask != 0) {
                    other.put(ChunkPos.asLong(chunks[i].x, chunks[i].z), mask);
                }
            }
        }
        return other;
    }

    /** Reads what one column takes away and gives, and the light it keeps when it is an open one. Returns its height. */
    private int readColumn(int x, int z, Spread blockLight, Spread skyLight, BlockPos.MutableBlockPos pos) {
        Chunk chunk = chunkAt(x, z);
        int column = column(x, z);
        if (chunk == null) {
            Arrays.fill(opacity, column, column + high, (byte) FULL);
            return UNKNOWN;
        }
        int height = chunk.getHeightMap()[(z & 15) << 4 | x & 15];
        boolean keep = open(x, z);
        IBlockState air = Blocks.AIR.getDefaultState();
        for (int y = 0; y < high; y++) {
            ExtendedBlockStorage section = chunk.getBlockStorageArray()[y >> 4];
            int takes = 1;
            int gives = 0;
            if (section != Chunk.NULL_BLOCK_STORAGE) {
                IBlockState state = section.get(x & 15, y & 15, z & 15);
                if (state != air) {
                    pos.setPos((firstX << 4) + x, y, (firstZ << 4) + z);
                    takes = Math.max(1, Math.min(FULL, state.getLightOpacity(world, pos)));
                    gives = Math.min(FULL, state.getLightValue(world, pos));
                }
                if (keep) {
                    gives = Math.max(gives, section.getBlockLight(x & 15, y & 15, z & 15));
                }
            }
            opacity[column + y] = (byte) takes;
            blockLight.start(column + y, gives);
            if (sky) {
                if (y >= height) {
                    skyLight.light[column + y] = FULL;
                } else if (keep && section != Chunk.NULL_BLOCK_STORAGE) {
                    skyLight.start(column + y, section.getSkyLight(x & 15, y & 15, z & 15));
                }
            }
        }
        return height;
    }

    /** Sky light enters below a roof from the side: from each open cell beside a column that is higher, and down from the lowest open cell. */
    private void openSky(int[] heights, Spread skyLight) {
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < deep; z++) {
                int own = heights[x * deep + z];
                if (own == UNKNOWN) {
                    continue;
                }
                int highest = own;
                highest = x > 0 ? Math.max(highest, heights[(x - 1) * deep + z]) : highest;
                highest = x < wide - 1 ? Math.max(highest, heights[(x + 1) * deep + z]) : highest;
                highest = z > 0 ? Math.max(highest, heights[x * deep + z - 1]) : highest;
                highest = z < deep - 1 ? Math.max(highest, heights[x * deep + z + 1]) : highest;
                for (int y = own; y <= highest && y < high; y++) {
                    skyLight.start(column(x, z) + y, FULL);
                }
            }
        }
    }

    /** One kind of light spreading through the area, the brightest cells first, so each cell is passed on once with its final light. */
    private final class Spread {
        final byte[] light = new byte[opacity.length];
        /** For each brightness the cells that got it, in {@code cells[l]} up to {@code count[l]}. */
        private final int[][] cells = new int[FULL + 1][256];
        private final int[] count = new int[FULL + 1];

        void start(int cell, int l) {
            if (l > 0) {
                light[cell] = (byte) l;
                if (count[l] == cells[l].length) {
                    cells[l] = Arrays.copyOf(cells[l], count[l] * 2);
                }
                cells[l][count[l]++] = cell;
            }
        }

        void run() {
            for (int l = FULL; l > 1; l--) {
                for (int n = 0; n < count[l]; n++) {
                    int cell = cells[l][n];
                    if (light[cell] != l) {
                        continue;
                    }
                    int y = cell % high;
                    int z = cell / high % deep;
                    int x = cell / high / deep;
                    pass(l, cell - 1, y > 0);
                    pass(l, cell + 1, y < high - 1);
                    pass(l, cell - high, z > 0);
                    pass(l, cell + high, z < deep - 1);
                    pass(l, cell - high * deep, x > 0);
                    pass(l, cell + high * deep, x < wide - 1);
                }
            }
        }

        private void pass(int l, int to, boolean inside) {
            // A block that lets nothing through has only the light it gives itself.
            if (inside && opacity[to] < FULL && l - opacity[to] > light[to]) {
                start(to, l - opacity[to]);
            }
        }
    }

    /** Puts the light of one chunk into its sections, and returns a bit for each section where it was another one. */
    private int store(Chunk chunk, int x0, int z0, byte[] block, byte[] skyOrNull, NibbleArray[] skyBefore) {
        int mask = 0;
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        for (int s = 0; s < high >> 4; s++) {
            if (sections[s] == Chunk.NULL_BLOCK_STORAGE) {
                // A missing section counts as open sky without block light; it is made when that is not what it holds.
                if (!lit(chunk, x0, z0, s, block, skyOrNull)) {
                    continue;
                }
                sections[s] = new ExtendedBlockStorage(s << 4, sky);
            }
            byte[] blockNow = nibbles(x0, z0, s, block);
            boolean same = Arrays.equals(blockNow, sections[s].getBlockLight().getData());
            sections[s].setBlockLight(new NibbleArray(blockNow));
            if (sky) {
                byte[] skyNow = nibbles(x0, z0, s, skyOrNull);
                same &= Arrays.equals(skyNow, (skyBefore[s] != null ? skyBefore[s] : sections[s].getSkyLight()).getData());
                sections[s].setSkyLight(new NibbleArray(skyNow));
            }
            if (!same) {
                mask |= 1 << s;
            }
        }
        if (mask != 0) {
            chunk.markDirty();
        }
        return mask;
    }

    /** Whether the section, which has no blocks, holds block light, or sky light below a roof. */
    private boolean lit(Chunk chunk, int x0, int z0, int s, byte[] block, byte[] skyOrNull) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int height = chunk.getHeightMap()[z << 4 | x];
                for (int y = s * 16; y < s * 16 + 16; y++) {
                    int cell = column(x0 + x, z0 + z) + y;
                    if (block[cell] != 0 || skyOrNull != null && y < height && skyOrNull[cell] != 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private byte[] nibbles(int x0, int z0, int s, byte[] light) {
        byte[] out = new byte[2048];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int from = column(x0 + x, z0 + z) + s * 16;
                for (int y = 0; y < 16; y++) {
                    int at = y << 8 | z << 4 | x;
                    out[at >> 1] |= light[from + y] << ((at & 1) << 2);
                }
            }
        }
        return out;
    }
}
