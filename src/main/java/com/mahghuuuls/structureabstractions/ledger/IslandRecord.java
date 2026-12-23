package com.mahghuuuls.structureabstractions.ledger;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.util.ResourceLocation;

/**
 * What an island placement keeps of its type and of the sea it stands in: the water depths it was
 * approved with, the block that fills the water under it, and for each column of its footprint the
 * lowest height that block fills. A plan holds the heights as planned; they become the real ones as
 * each part is written, so what was filled is still known after a restart.
 */
public final class IslandRecord {

    /** In place of a height: the column gets no fill. Height 0 is the lowest a sea floor can have, so it is never filled. */
    public static final int NONE = 0;

    private final int minDepth;
    private final int maxDepth;
    private final ResourceLocation block;
    private final int metadata;
    private final Box columns;
    private final byte[] lowest;

    /**
     * @param block   the fill block's name
     * @param columns the columns the heights belong to; its heights do not matter
     */
    public IslandRecord(int minDepth, int maxDepth, ResourceLocation block, int metadata, Box columns) {
        this(minDepth, maxDepth, block, metadata, columns, new byte[columns.sizeX() * columns.sizeZ()]);
    }

    IslandRecord(int minDepth, int maxDepth, ResourceLocation block, int metadata, Box columns, byte[] lowest) {
        if (lowest.length != columns.sizeX() * columns.sizeZ()) {
            throw new IllegalArgumentException(lowest.length + " fill heights for " + columns.sizeX() + " by " + columns.sizeZ() + " columns");
        }
        this.minDepth = minDepth;
        this.maxDepth = maxDepth;
        this.block = block;
        this.metadata = metadata;
        this.columns = Box.between(columns.minX(), 0, columns.minZ(), columns.maxX(), 0, columns.maxZ());
        this.lowest = lowest;
    }

    public int minDepth() {
        return minDepth;
    }

    public int maxDepth() {
        return maxDepth;
    }

    /** The name of the fill block. It may not be registered any more. */
    public ResourceLocation block() {
        return block;
    }

    public int metadata() {
        return metadata;
    }

    /** The columns the heights belong to, at height 0. */
    public Box columns() {
        return columns;
    }

    /** The lowest height filled in a column of {@link #columns}, or {@link #NONE}. */
    public int lowest(int x, int z) {
        return lowest[index(x, z)] & 0xFF;
    }

    /** Sets a column's lowest filled height, for a record that no placement holds yet. */
    public void fillFrom(int x, int z, int y) {
        lowest[index(x, z)] = (byte) y;
    }

    /** The heights, column by column along x, then row by row along z, as they are saved. */
    byte[] heights() {
        return lowest.clone();
    }

    /** The same with heights of its own. */
    IslandRecord copy() {
        return new IslandRecord(minDepth, maxDepth, block, metadata, columns, heights());
    }

    /** Takes over the heights of the other record's columns, which must lie inside these. */
    void take(IslandRecord part) {
        for (int x = part.columns.minX(); x <= part.columns.maxX(); x++) {
            for (int z = part.columns.minZ(); z <= part.columns.maxZ(); z++) {
                lowest[index(x, z)] = part.lowest[part.index(x, z)];
            }
        }
    }

    private int index(int x, int z) {
        if (x < columns.minX() || x > columns.maxX() || z < columns.minZ() || z > columns.maxZ()) {
            throw new IllegalArgumentException("column " + x + " " + z + " is outside " + columns);
        }
        return (z - columns.minZ()) * columns.sizeX() + x - columns.minX();
    }

    @Override
    public String toString() {
        return "water depth " + minDepth + " to " + maxDepth + ", fill " + block + (metadata == 0 ? "" : " " + metadata);
    }
}
