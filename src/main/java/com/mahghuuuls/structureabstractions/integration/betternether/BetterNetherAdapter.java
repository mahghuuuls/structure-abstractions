package com.mahghuuuls.structureabstractions.integration.betternether;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The BetterNether adapter: its verified build, Mixin configuration and promise. */
public final class BetterNetherAdapter {

    public static final String ID = "betternether";

    /** BetterNether RotN Edition 0.1.9.4, {@code BetterNetherRotN-1.12.2-0.1.9.4.jar}. */
    private static final String BUILD_0_1_9_4 = "0b89ac61174b8555573b8916159db082881f9da5de2632232a155ee330e4bece";

    public static final Adapter ADAPTER = new Adapter(ID, "BetterNether", "betternether",
            "mixins.structureabstractions.betternether.json", "Prevent", "Avoid",
            "Cities, and small buildings and altars, which are only checked; bone piles and plants are not covered, "
                    + "nor is the smoothing of its land, which can leave an underground structure incomplete; a city begun before the adapter was on is finished wherever it stands",
            BUILD_0_1_9_4)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherHooks");

    private BetterNetherAdapter() {
    }
}
