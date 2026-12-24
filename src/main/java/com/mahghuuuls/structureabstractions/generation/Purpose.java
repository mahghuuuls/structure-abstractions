package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

/** Who asks for a candidate: world generation, an operator's test placement, or a mod's request under a key. */
final class Purpose {

    static final Purpose GENERATION = new Purpose(false, false, null, null, null);
    static final Purpose TEST = test(false, null);

    /** Whether the placement is marked as a test. */
    final boolean test;
    /** Whether the placement may be too big, because it is built in one step. */
    final boolean limited;

    /** The key of the mod's request, or null for the other two. */
    @Nullable
    final String requestKey;
    /** What the mod's request asks about its land beyond the rules of generation, or null for the other two. */
    @Nullable
    final RequestedLand land;
    /** The seed an operator arranges random rooms by, or null to draw one. */
    @Nullable
    final Long layoutSeed;

    private Purpose(boolean test, boolean limited, @Nullable String requestKey, @Nullable RequestedLand land, @Nullable Long layoutSeed) {
        this.test = test;
        this.limited = limited;
        this.requestKey = requestKey;
        this.land = land;
        this.layoutSeed = layoutSeed;
    }

    /**
     * A test placement.
     *
     * @param anySize    whether it may be too big for one step: the operator knows that the server waits for it
     * @param layoutSeed the seed for random rooms, or null
     */
    static Purpose test(boolean anySize, @Nullable Long layoutSeed) {
        return new Purpose(true, !anySize, null, null, layoutSeed);
    }

    /** A request under a key not used before in the dimension. */
    static Purpose request(String key, RequestedLand land) {
        return new Purpose(false, true, key, land, null);
    }
}
