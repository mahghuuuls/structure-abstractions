package com.mahghuuuls.structureabstractions.ledger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import javax.annotation.Nullable;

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

    /** Far more columns than an island can have; a record that names more is broken. */
    static final int MOST_COLUMNS = 1 << 20;

    private final int minDepth;
    private final int maxDepth;
    private final ResourceLocation block;
    private final int metadata;
    private final Box columns;
    private final byte[] lowest;
    /** {@link #lowest} compressed, or null when it changed since. Every save writes every island, and a finished one never changes. */
    @Nullable
    private byte[] packed;

    /**
     * @param block   the fill block's name
     * @param columns the columns the heights belong to; its heights do not matter
     */
    public IslandRecord(int minDepth, int maxDepth, ResourceLocation block, int metadata, Box columns) {
        this(minDepth, maxDepth, block, metadata, columns, new byte[columns.sizeX() * columns.sizeZ()]);
    }

    private IslandRecord(int minDepth, int maxDepth, ResourceLocation block, int metadata, Box columns, byte[] lowest) {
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
        packed = null;
    }

    /** The heights, column by column along x, then row by row along z, compressed, as they are saved. Not to be changed. */
    byte[] packed() {
        if (packed == null) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (DeflaterOutputStream deflater = new DeflaterOutputStream(out)) {
                deflater.write(lowest);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            packed = out.toByteArray();
        }
        return packed;
    }

    /** A record as it was saved, or null when the compressed heights are not one for each column. */
    @Nullable
    static IslandRecord unpack(int minDepth, int maxDepth, ResourceLocation block, int metadata, Box columns, byte[] packed) {
        byte[] heights = new byte[columns.sizeX() * columns.sizeZ()];
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(packed)))) {
            in.readFully(heights);
            if (in.read() >= 0) {
                return null;
            }
        } catch (IOException e) {
            return null;
        }
        IslandRecord record = new IslandRecord(minDepth, maxDepth, block, metadata, columns, heights);
        record.packed = packed;
        return record;
    }

    /** The same with heights of its own. */
    IslandRecord copy() {
        return new IslandRecord(minDepth, maxDepth, block, metadata, columns, lowest.clone());
    }

    /** Takes over the heights of the other record's columns, which must lie inside these. */
    void take(IslandRecord part) {
        packed = null;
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
