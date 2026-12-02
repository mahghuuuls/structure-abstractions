package com.mahghuuuls.structureabstractions.geometry;

import javax.annotation.Nullable;

/**
 * An axis-aligned box of whole blocks. Both corners are inclusive, so a single block is a box whose
 * minimum and maximum corners are equal. Immutable.
 */
public final class Box {

    /** Width and length in blocks of the area one chunk's population may write into. */
    public static final int POPULATION_AREA_SIZE = 16;
    /** How far a chunk's population area is offset from the chunk, in blocks along X and along Z. */
    public static final int POPULATION_AREA_OFFSET = 8;

    /** The lowest coordinate, along one axis, of the population area of the chunk at {@code chunkCoord}. */
    public static int populationAreaMin(int chunkCoord) {
        return chunkCoord * 16 + POPULATION_AREA_OFFSET;
    }

    /** The chunk, along one axis, whose population area holds coordinate {@code coord}. */
    public static int populationAreaChunk(int coord) {
        return Math.floorDiv(coord - POPULATION_AREA_OFFSET, 16);
    }

    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;

    private Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
    }

    /** A box spanning two corner blocks given in any order. */
    public static Box between(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Box(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2), Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    /** A box with its minimum corner at the given block and the given size in blocks (each at least 1). */
    public static Box ofSize(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1) {
            throw new IllegalArgumentException("box size must be at least 1 in every axis");
        }
        return new Box(minX, minY, minZ, minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
    }

    public int minX() {
        return minX;
    }

    public int minY() {
        return minY;
    }

    public int minZ() {
        return minZ;
    }

    public int maxX() {
        return maxX;
    }

    public int maxY() {
        return maxY;
    }

    public int maxZ() {
        return maxZ;
    }

    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    /** True when every block of the other box is inside this box. */
    public boolean contains(Box other) {
        return other.minX >= minX && other.maxX <= maxX
                && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    /** True when the two boxes share at least one block. Boxes that only touch do not intersect. */
    public boolean intersects(Box other) {
        return minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** True when the two boxes stand over at least one common column, at any heights. */
    public boolean sharesColumnsWith(Box other) {
        return minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /**
     * The number of whole block columns between the two boxes horizontally, ignoring height. The
     * gap is measured along X and along Z separately and the larger one counts, so the clear zone
     * around a box is square. Overlapping or touching boxes have a gap of 0. Height plays no part,
     * so stacked boxes have a gap of 0. Per axis the gap never exceeds the straight-line distance,
     * so a required gap is never weaker than a distance rule; along diagonals it is stricter.
     */
    public int horizontalGap(Box other) {
        return Math.max(axisGap(minX, maxX, other.minX, other.maxX), axisGap(minZ, maxZ, other.minZ, other.maxZ));
    }

    private static int axisGap(int aMin, int aMax, int bMin, int bMax) {
        return Math.max(0, Math.max(bMin - aMax - 1, aMin - bMax - 1));
    }

    /** The part of this box inside another box's columns, at this box's heights,
     * or null when their columns do not meet. */
    @Nullable
    public Box withinColumns(Box columns) {
        int x1 = Math.max(minX, columns.minX);
        int x2 = Math.min(maxX, columns.maxX);
        int z1 = Math.max(minZ, columns.minZ);
        int z2 = Math.min(maxZ, columns.maxZ);
        return x1 > x2 || z1 > z2 ? null : new Box(x1, minY, z1, x2, maxY, z2);
    }
    /** The smallest box containing both boxes. */
    public Box union(Box other) {
        return new Box(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
    }

    public Box offset(int dx, int dy, int dz) {
        return new Box(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    /** True when the box is no wider and no longer than one population area. */
    public boolean fitsInPopulationArea() {
        return sizeX() <= POPULATION_AREA_SIZE && sizeZ() <= POPULATION_AREA_SIZE;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Box)) {
            return false;
        }
        Box b = (Box) o;
        return minX == b.minX && minY == b.minY && minZ == b.minZ && maxX == b.maxX && maxY == b.maxY && maxZ == b.maxZ;
    }

    @Override
    public int hashCode() {
        int h = minX;
        h = 31 * h + minY;
        h = 31 * h + minZ;
        h = 31 * h + maxX;
        h = 31 * h + maxY;
        return 31 * h + maxZ;
    }

    @Override
    public String toString() {
        return "[" + minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ + "]";
    }
}
