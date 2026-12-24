package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

/** Who asks for a candidate: world generation, an operator's test placement, or a mod's request under a key. */
final class Purpose {

    static final Purpose GENERATION = new Purpose(false, false, null, null, null);
    static final Purpose TEST = new Purpose(true, true, null, null, null);
    /** A test placement of any size: the operator knows that the server waits for it. */
    static final Purpose TEST_OF_ANY_SIZE = new Purpose(true, false, null, null, null);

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

    /** The door a test placement opens, or null. */
    @Nullable
    final String openDoor;

    private Purpose(boolean test, boolean limited, @Nullable String requestKey, @Nullable RequestedLand land, @Nullable String openDoor) {
        this.test = test;
        this.limited = limited;
        this.requestKey = requestKey;
        this.land = land;
        this.openDoor = openDoor;
    }

    /** A test placement of any size with one door of its template opened. */
    static Purpose testWithOpenDoor(String door) {
        return new Purpose(true, false, null, null, door);
    }

    /** A request under a key not used before in the dimension. */
    static Purpose request(String key, RequestedLand land) {
        return new Purpose(false, true, key, land, null);
    }
}
