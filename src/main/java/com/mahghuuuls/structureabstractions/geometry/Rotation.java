package com.mahghuuuls.structureabstractions.geometry;

/**
 * A quarter-turn rotation about the vertical axis. Turns are clockwise when seen from above
 * (positive Y): east turns to south, south to west, west to north, north to east.
 *
 * <p>Positions are rotated through {@link TemplateTransform}, which owns how a rotated template
 * sits in the world; the position formulas here are package-private for that reason.
 */
public enum Rotation {
    NONE(0),
    CLOCKWISE_90(1),
    CLOCKWISE_180(2),
    CLOCKWISE_270(3);

    private final int quarterTurns;

    Rotation(int quarterTurns) {
        this.quarterTurns = quarterTurns;
    }

    /** Number of clockwise quarter turns, 0 to 3. */
    public int quarterTurns() {
        return quarterTurns;
    }

    /** The clockwise angle in degrees: 0, 90, 180 or 270, as operators type and read it. */
    public int degrees() {
        return quarterTurns * 90;
    }

    /** The rotation with the given number of clockwise quarter turns; any integer is accepted. */
    public static Rotation byQuarterTurns(int turns) {
        return values()[Math.floorMod(turns, 4)];
    }

    /** Width (X) of a template footprint after rotation. */
    public int rotatedSizeX(int sizeX, int sizeZ) {
        return quarterTurns % 2 == 0 ? sizeX : sizeZ;
    }

    /** Length (Z) of a template footprint after rotation. */
    public int rotatedSizeZ(int sizeX, int sizeZ) {
        return quarterTurns % 2 == 0 ? sizeZ : sizeX;
    }

    /**
     * Rotated X of template position (x, z) in a template sizeX wide and sizeZ long. The rotated
     * footprint again starts at 0, so results run from 0 to the rotated width minus 1.
     */
    int rotateX(int x, int z, int sizeX, int sizeZ) {
        switch (this) {
            case CLOCKWISE_90:
                return sizeZ - 1 - z;
            case CLOCKWISE_180:
                return sizeX - 1 - x;
            case CLOCKWISE_270:
                return z;
            default:
                return x;
        }
    }

    /** Rotated Z of template position (x, z); see {@link #rotateX}. */
    int rotateZ(int x, int z, int sizeX, int sizeZ) {
        switch (this) {
            case CLOCKWISE_90:
                return x;
            case CLOCKWISE_180:
                return sizeZ - 1 - z;
            case CLOCKWISE_270:
                return sizeX - 1 - x;
            default:
                return z;
        }
    }

    /** A box of template positions rotated inside a template sizeX wide and sizeZ long. */
    Box rotate(Box box, int sizeX, int sizeZ) {
        int x1 = rotateX(box.minX(), box.minZ(), sizeX, sizeZ);
        int z1 = rotateZ(box.minX(), box.minZ(), sizeX, sizeZ);
        int x2 = rotateX(box.maxX(), box.maxZ(), sizeX, sizeZ);
        int z2 = rotateZ(box.maxX(), box.maxZ(), sizeX, sizeZ);
        return Box.between(x1, box.minY(), z1, x2, box.maxY(), z2);
    }

    /**
     * A horizontal direction index rotated by this rotation. Indexes follow the clockwise order
     * south 0, west 1, north 2, east 3, which is the order Minecraft uses for horizontal facings.
     */
    int rotateHorizontalIndex(int index) {
        return Math.floorMod(index + quarterTurns, 4);
    }
}
