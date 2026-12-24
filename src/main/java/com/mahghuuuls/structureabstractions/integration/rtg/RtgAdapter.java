package com.mahghuuuls.structureabstractions.integration.rtg;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Realistic Terrain Generation adapter: its verified build, Mixin configuration and promise. */
public final class RtgAdapter {

    public static final String ID = "rtg";

    /** Realistic Terrain Generation 9.0.4, {@code RTG-1.12.2-9.0.4.jar}. */
    private static final String BUILD_9_0_4 = "51d35d965c4031a9cf5ddab3c2a3ac849238e124e1b8d230309f1f1f0c6bfa59";

    public static final Adapter ADAPTER = new Adapter(ID, "Realistic Terrain Generation", "rtg",
            "mixins.structureabstractions.rtg.json", "Prevent", "Avoid",
            "Springs, and the ponds it digs on land of other world types: a chunk whose springs or ponds could reach a library placement "
                    + "built in parts gets none, as the game's own lakes and springs", BUILD_9_0_4)
            .withHookClasses("com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks");

    private RtgAdapter() {
    }
}
