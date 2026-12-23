package com.mahghuuuls.structureabstractions.generation;

/**
 * The downward ground search, apart from world access so it can be tested without a game: which
 * block under a height is the first that holds up what is built on it.
 */
final class GroundRule {

    /** What a block is to the ground search. */
    enum Kind {
        /** Holds up what is on it. */
        GROUND,
        /** Air, a liquid, or what grows or lies on the ground: the search passes over it. */
        PASSED_OVER,
        /** Sand, gravel and the like: ground only when what is under it holds it up. */
        FALLING
    }

    /** The kind of the block at a height of one column. */
    interface Column {
        Kind at(int y);
    }

    private GroundRule() {
    }

    /** The block kind of each height of one column, for {@link #groundHeight}. */
    interface Kinds {
        ChunkSummary.Kind at(int y);
    }

    /**
     * The ground height of a column, searched down from {@code top}, the height map value: the
     * highest block that is neither open nor a liquid; {@link Terrain#LIQUID} when the first such
     * block from the top is lava or another liquid, or water that is not allowed; 0 when there is
     * no ground above height 0.
     */
    static int groundHeight(Kinds column, int top, boolean allowWater) {
        for (int y = top; y > 0; y--) {
            ChunkSummary.Kind k = column.at(y);
            if (k == ChunkSummary.Kind.OPEN || (k == ChunkSummary.Kind.WATER && allowWater)) {
                continue;
            }
            if (k == ChunkSummary.Kind.WATER || k == ChunkSummary.Kind.LAVA) {
                return Terrain.LIQUID;
            }
            return y;
        }
        return 0;
    }

    /**
     * The depth of the open sea in a column: the number of blocks from its surface down to the first
     * ground block under it, the surface block counted, open space in the water too. 0 when the column
     * has no open sea: no water at the surface, something above it, lava below it or no floor.
     *
     * @param waterAtSurface whether the block at {@code surface} is water, or ice, which floats on it
     * @param highest        the highest ground or liquid block of the column
     */
    static int waterDepth(Kinds column, boolean waterAtSurface, int surface, int highest) {
        if (!waterAtSurface || highest != surface) {
            return 0;
        }
        for (int y = surface - 1; y >= 0; y--) {
            ChunkSummary.Kind k = column.at(y);
            if (k == ChunkSummary.Kind.LAVA) {
                return 0;
            }
            if (k == ChunkSummary.Kind.SOLID || k == ChunkSummary.Kind.FALLING) {
                return surface - y;
            }
        }
        return 0;
    }

    /** What a block kind is to the downward ground search: open space and liquids are passed over. */
    static Kind searchKind(ChunkSummary.Kind kind) {
        switch (kind) {
            case SOLID:
                return Kind.GROUND;
            case FALLING:
                return Kind.FALLING;
            default:
                return Kind.PASSED_OVER;
        }
    }

    /**
     * The highest height at or below {@code y} and no lower than {@code y - limit} whose block
     * holds up what is built on it, or {@link Terrain#NONE}. A run of falling blocks counts as
     * ground only when the block under the whole run is ground; on anything passed over (air, a
     * liquid, a plant, leaves, a log) it is treated as falling, which is safe, and the search goes
     * on below it. Heights below 0 are never ground.
     */
    static int groundBelow(Column column, int y, int limit) {
        int lowest = Math.max(0, y - limit);
        int at = y;
        while (at >= lowest) {
            Kind kind = column.at(at);
            if (kind == Kind.GROUND) {
                return at;
            }
            if (kind == Kind.FALLING) {
                int under = at - 1;
                while (under >= 0 && column.at(under) == Kind.FALLING) {
                    under--;
                }
                if (under >= 0 && column.at(under) == Kind.GROUND) {
                    return at;
                }
                at = under;
                continue;
            }
            at--;
        }
        return Terrain.NONE;
    }
}
