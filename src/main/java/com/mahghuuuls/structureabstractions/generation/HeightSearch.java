package com.mahghuuuls.structureabstractions.generation;

import java.util.BitSet;

import javax.annotation.Nullable;

/**
 * The heights of a range that are left while the columns of a spot are asked one after the other.
 * Those left are taken from a seeded start upward and then from the lowest, so the height does not
 * depend on who explored first.
 */
class HeightSearch {

    /** No height is left. */
    static final int NONE = OpenSpace.NONE;

    private final int lowest;
    private final int span;
    private final int start;
    private final BitSet left = new BitSet();
    @Nullable
    private String whyNotAtStart;

    /** @param start any number; it is brought into the range */
    HeightSearch(int lowest, int highest, int start) {
        this.lowest = lowest;
        this.span = highest - lowest + 1;
        this.start = lowest + Math.floorMod(start, span);
        left.set(0, span);
    }

    /** The lowest height that is left, or {@link #NONE}. */
    final int lowestLeft() {
        return leftFrom(lowest);
    }

    /** The lowest height at or above this one that is left, or {@link #NONE}. */
    final int leftFrom(int y) {
        int i = left.nextSetBit(y - lowest);
        return i < 0 ? NONE : lowest + i;
    }

    /** Takes a height away; the reason is kept when it is the first for the start height. */
    final void drop(int y, String why) {
        left.clear(y - lowest);
        if (y == start && whyNotAtStart == null) {
            whyNotAtStart = "y " + y + ": " + why;
        }
    }

    /** What was wrong first at the start height, or null while nothing was. */
    @Nullable
    final String whyNotAtStart() {
        return whyNotAtStart;
    }

    /** The first height to try, or {@link #NONE}. */
    final int first() {
        return next(start, 0);
    }

    /** The height to try after this one, or {@link #NONE} when each was tried. */
    final int after(int y) {
        return next(y + 1, Math.floorMod(y - start, span) + 1);
    }

    private int next(int from, int done) {
        for (int tried = done; tried < span; tried++) {
            int i = Math.floorMod(from - lowest + tried - done, span);
            if (left.get(i)) {
                return lowest + i;
            }
        }
        return NONE;
    }
}
