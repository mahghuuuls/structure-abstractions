package com.mahghuuuls.structureabstractions.integration.dungeonadditions;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Unseen's Dungeon Additions adapter: its verified build, Mixin configuration and promise. */
public final class DungeonAdditionsAdapter {

    public static final String ID = "dungeonadditions";

    /** Unseen's Dungeon Additions 1.7.5, {@code unseens_dungeon_additions-1.7.5.jar}. */
    private static final String BUILD_1_7_5 = "5dfc1c4dc3897d716c1251c89455caf55a4d49e768938971e947ea1b55e79c47";

    public static final Adapter ADAPTER = new Adapter(ID, "Unseen's Dungeon Additions", "da",
            "mixins.structureabstractions.dungeonadditions.json", "Prevent", "Avoid",
            "All its large structures in the overworld, the Nether and the End; other small things it places are not covered", BUILD_1_7_5)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.dungeonadditions.DungeonAdditionsHooks");

    private DungeonAdditionsAdapter() {
    }
}
