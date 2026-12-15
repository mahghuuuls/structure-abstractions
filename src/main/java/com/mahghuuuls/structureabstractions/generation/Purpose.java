package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

/** Who asks for a candidate: world generation, an operator's test placement, or a mod's request under a key. */
final class Purpose {

    static final Purpose GENERATION = new Purpose(null);
    static final Purpose TEST = new Purpose(null);

    /** The key of the mod's request, or null for the other two. */
    @Nullable
    final String requestKey;

    private Purpose(@Nullable String requestKey) {
        this.requestKey = requestKey;
    }

    /** A request under a key not used before in the dimension. */
    static Purpose request(String key) {
        return new Purpose(key);
    }
}
