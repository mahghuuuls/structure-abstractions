package com.mahghuuuls.structureabstractions.integration.endexpansion;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The End Expansion adapter: its verified build, Mixin configuration and promise. */
public final class EndExpansionAdapter {

    public static final String ID = "endexpansion";

    /** End Expansion 1.3, {@code end_expansion_v1.3.jar}. */
    private static final String BUILD_1_3 = "5138d5452f9e9abd5a0ccb9483d83be52b0607ba24bed2896a863fc8e7d6105a";

    public static final Adapter ADAPTER = new Adapter(ID, "End Expansion", "ee",
            "mixins.structureabstractions.endexpansion.json", "Prevent", "Avoid",
            "The Ashed King Fortress, Lamented Islands, End Vaults, Ash Towers, Ashed Mines and Barrend Crypts; its caves, camps, small ruins and trees are not covered", BUILD_1_3)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.endexpansion.EndExpansionHooks");

    private EndExpansionAdapter() {
    }
}
