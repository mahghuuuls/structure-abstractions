package com.mahghuuuls.structureabstractions.integration.dungeons2;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Dungeons2 adapter: its verified build, Mixin configuration and promise. */
public final class DungeonsAdapter {

    public static final String ID = "dungeons2";

    /** Dungeons2 2.1.0, {@code dungeons2-1.12.2-2.1.0.jar}. */
    private static final String BUILD_2_1_0 = "d18667902b76c8261c27a48392cc365a9a2d95d05c9ed59a5407e675e45cdcc2";

    public static final Adapter ADAPTER = new Adapter(ID, "Dungeons2", "dungeons2",
            "mixins.structureabstractions.dungeons2.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library", BUILD_2_1_0)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.dungeons2.DungeonsEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.dungeons2.DungeonsHooks");

    private DungeonsAdapter() {
    }
}
