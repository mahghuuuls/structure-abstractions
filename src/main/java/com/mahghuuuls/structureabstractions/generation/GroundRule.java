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
