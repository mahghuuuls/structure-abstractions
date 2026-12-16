package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

/** Who asks for a candidate: world generation, an operator's test placement, or a mod's request under a key. */
final class Purpose {

    static final Purpose GENERATION = new Purpose(null, null);
    static final Purpose TEST = new Purpose(null, null);

    /** The key of the mod's request, or null for the other two. */
    @Nullable
    final String requestKey;
    /** What the mod's request asks about its land beyond the rules of generation, or null for the other two. */
    @Nullable
    final RequestedLand land;

    private Purpose(@Nullable String requestKey, @Nullable RequestedLand land) {
        this.requestKey = requestKey;
        this.land = land;
    }

    /** A request under a key not used before in the dimension. */
    static Purpose request(String key, RequestedLand land) {
        return new Purpose(key, land);
    }
}
