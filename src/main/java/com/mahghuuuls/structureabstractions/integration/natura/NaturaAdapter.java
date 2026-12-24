package com.mahghuuuls.structureabstractions.integration.natura;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Natura Legacy adapter: its verified build, Mixin configuration and promise. */
public final class NaturaAdapter {

    public static final String ID = "natura";

    /** Natura Legacy 4.6.2, {@code natura-legacy-1.12.2-4.6.2.jar}. */
    private static final String BUILD_4_6_2 = "912bf41c93bd99f56bbec430e1fcbfa6d363d4d03fa2ede98ca9a5dbb71b3865";

    public static final Adapter ADAPTER = new Adapter(ID, "Natura Legacy", "natura",
            "mixins.structureabstractions.natura.json", "Prevent", "Avoid",
            "Redwoods only: world generation plants none within about 25 columns of a library placement, also above a deep one; "
                    + "a redwood that grows from a sapling is not stopped", BUILD_4_6_2)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.natura.RedwoodReach",
                    "com.mahghuuuls.structureabstractions.integration.natura.NaturaHooks");

    private NaturaAdapter() {
    }
}
