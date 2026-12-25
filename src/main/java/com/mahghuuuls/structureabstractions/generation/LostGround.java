package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The columns of one part that lost their ground since the plan was made. What decorates the land can
 * break the thin roof of a cave, for example a patch of gravel that falls into it. The structure is
 * built over such a hole as it was planned: with the foundation the plan recorded, and nothing deeper.
 * With more than {@link #MOST} of them the land is not the planned one.
 */
final class LostGround {

    static final int MOST = 64;

    private final VolumeSet planned;
    private final Set<String> columns = new LinkedHashSet<>();

    /** @param planned the foundation the plan recorded */
    LostGround(VolumeSet planned) {
        this.planned = planned;
    }

    /** Counts a column once, however often it is added. */
    void add(int x, int z) {
        columns.add(x + " " + z);
    }

    boolean contains(int x, int z) {
        return !columns.isEmpty() && columns.contains(x + " " + z);
    }

    boolean tooMuch() {
        return columns.size() > MOST;
    }

    /** The height below the lowest recorded foundation cell of a column, no deeper than {@code depth} below {@code top}; {@code top} when it has none. */
    int plannedGround(int x, int top, int z, int depth) {
        for (int y = top - depth; y <= top; y++) {
            if (planned.contains(x, y, z)) {
                return y - 1;
            }
        }
        return top;
    }

    /** How many there are and the first of them, for the log. */
    @Override
    public String toString() {
        return columns.size() + " columns lost their ground, the first at " + columns.iterator().next();
    }
}
