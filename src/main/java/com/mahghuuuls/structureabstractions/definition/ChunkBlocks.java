package com.mahghuuuls.structureabstractions.definition;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.state.IBlockState;

/**
 * The blocks that something places in the columns of one chunk, by world position. Of two blocks
 * for one place the later one counts. Whoever looks at a whole placement asks for one chunk after
 * the other, so that a big structure never needs a list of all its blocks at once.
 */
public final class ChunkBlocks {

    /** The blocks lie below this height, from 0 up. */
    public static final int HEIGHT = 256;
    private static final int SECTIONS = HEIGHT / 16;

    private final int chunkX;
    private final int chunkZ;
    /** The states of each 16 blocks of height, made when the first block comes. */
    private final IBlockState[][] sections = new IBlockState[SECTIONS][];

    public ChunkBlocks(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public void put(int x, int y, int z, IBlockState state) {
        if (x >> 4 != chunkX || z >> 4 != chunkZ) {
            throw new IllegalArgumentException(x + "," + y + "," + z + " is not in chunk " + chunkX + "," + chunkZ);
        }
        IBlockState[] section = sections[y >> 4];
        if (section == null) {
            section = sections[y >> 4] = new IBlockState[4096];
        }
        section[place(x, y, z)] = state;
    }

    public void remove(int x, int y, int z) {
        if (get(x, y, z) != null) {
            sections[y >> 4][place(x, y, z)] = null;
        }
    }

    /** The block placed there, or null when none is. The position must be in the chunk. */
    @Nullable
    public IBlockState get(int x, int y, int z) {
        IBlockState[] section = y < 0 || y >> 4 >= SECTIONS ? null : sections[y >> 4];
        return section == null ? null : section[place(x, y, z)];
    }

    private static int place(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    /** Everything that is placed, one chunk at a time. */
    public interface Source {
        /** A box whose columns hold every placed block; its heights do not matter. */
        Box columns();

        /** The placed blocks in the columns of one chunk. */
        ChunkBlocks in(int chunkX, int chunkZ);
    }

    /** What {@link #forEach} hands each block to. */
    public interface Visitor {
        void block(int x, int y, int z, IBlockState state);
    }

    /** Every block, column after column, each column from the bottom up. */
    public void forEach(Visitor visitor) {
        for (int column = 0; column < 256; column++) {
            int x = (chunkX << 4) + (column >> 4);
            int z = (chunkZ << 4) + (column & 15);
            for (int s = 0; s < SECTIONS; s++) {
                if (sections[s] == null) {
                    continue;
                }
                for (int y = s << 4; y < (s + 1) << 4; y++) {
                    IBlockState state = sections[s][place(x, y, z)];
                    if (state != null) {
                        visitor.block(x, y, z, state);
                    }
                }
            }
        }
    }
}
