package com.mahghuuuls.structureabstractions.integration.rexs;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one Rex's structure may write, from the verified 2.5.0 build: the template placed
 * at its position with its rotation (including the chests that replace its data blocks), and
 * the foundation Rex's fills below it, at most 10 blocks down. Rex's walks the foundation with
 * its own steps per rotation, which match the template's turn for the two rotations this build
 * uses (none and half a turn) but not for a quarter turn; the envelope covers both walks.
 */
final class RexsEnvelope {

    /** How far below the position Rex's fills its foundation. */
    static final int FOUNDATION_DEPTH = 10;

    private RexsEnvelope() {
    }

    /**
     * @param quarterTurns the template's clockwise rotation in quarter turns, 0 to 3
     * @return null for a template with no size in some axis: it places no block, and Rex's
     *         fills no foundation under it, since its foundation walk covers the template's area
     */
    @Nullable
    static Box of(int x, int y, int z, int sizeX, int sizeY, int sizeZ, int quarterTurns) {
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1) {
            return null;
        }
        int ex = sizeX - 1;
        int ez = sizeZ - 1;
        Box template;
        int stepX;
        int stepZ;
        switch (quarterTurns & 3) {
            case 1: // clockwise 90: template (a, c) lands at (-c, a)
                template = Box.between(x - ez, y, z, x, y + sizeY - 1, z + ex);
                stepX = -1;
                stepZ = 1;
                break;
            case 2: // 180: (a, c) lands at (-a, -c)
                template = Box.between(x - ex, y, z - ez, x, y + sizeY - 1, z);
                stepX = -1;
                stepZ = -1;
                break;
            case 3: // counterclockwise 90: (a, c) lands at (c, -a)
                template = Box.between(x, y, z - ex, x + ez, y + sizeY - 1, z);
                stepX = 1;
                stepZ = -1;
                break;
            default:
                template = Box.between(x, y, z, x + ex, y + sizeY - 1, z + ez);
                stepX = 1;
                stepZ = 1;
                break;
        }
        Box foundation = Box.between(x, y - FOUNDATION_DEPTH, z, x + stepX * ex, y - 1, z + stepZ * ez);
        return template.union(foundation);
    }
}
