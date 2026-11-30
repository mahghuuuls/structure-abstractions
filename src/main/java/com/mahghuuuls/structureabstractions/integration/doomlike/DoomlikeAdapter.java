package com.mahghuuuls.structureabstractions.integration.doomlike;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Doomlike Dungeons adapter: its verified build, Mixin configuration and promise. */
public final class DoomlikeAdapter {

    public static final String ID = "doomlike";

    /** Doomlike Dungeons 1.14.17, {@code dldungeonsjbg-1.14.17-MC1.12.2.jar}. */
    private static final String BUILD_1_14_17 = "ee9b54c35280c5d9ee70ac50e0c47d5bff51d4c2ac0c10240e2ce54824a9d9c6";

    public static final Adapter ADAPTER = new Adapter(ID, "Doomlike Dungeons", "dldungeonsjbg",
            "mixins.structureabstractions.doomlike.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; "
                    + "a dungeon's parts built before the adapter was active stay; "
                    + "a dungeon that Doomlike Dungeons plans again after a restart is decided again, and its parts built under the earlier plan stay; "
                    + "a rare chain of breaking plants or liquid cascade can pass the recorded envelope", BUILD_1_14_17)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.doomlike.DoomlikeEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.doomlike.DoomlikeHooks");

    private DoomlikeAdapter() {
    }
}
