package com.mahghuuuls.structureabstractions.integration.biomesoplenty;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Biomes O' Plenty adapter: its verified build, Mixin configuration and promise. */
public final class BiomesOPlentyAdapter {

    public static final String ID = "biomesoplenty";

    /** Biomes O' Plenty 7.0.1.2445, {@code BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar}. */
    private static final String BUILD_7_0_1_2445 = "1c53d3ee39f557162591f618c58b79dc6861d24522ef785794ee4a815f8a3908";

    public static final Adapter ADAPTER = new Adapter(ID, "Biomes O' Plenty", "biomesoplenty",
            "mixins.structureabstractions.biomesoplenty.json", "Prevent", "Avoid",
            "Lakes only, of water, quicksand and its other liquids: a chunk whose lakes could reach a library placement built in parts gets none, "
                    + "as the game's own lakes", BUILD_7_0_1_2445)
            .withHookClasses("com.mahghuuuls.structureabstractions.integration.biomesoplenty.BiomesOPlentyHooks");

    private BiomesOPlentyAdapter() {
    }
}
