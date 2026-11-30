package com.mahghuuuls.structureabstractions.integration.chocolatequest;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Chocolate Quest Repoured adapter: its verified build, Mixin configuration and promise. */
public final class ChocolateQuestAdapter {

    public static final String ID = "chocolatequest";

    /** Chocolate Quest Repoured 2.8.0B, {@code Chocolate_Quest_Repoured-1.12.2-2.8.0B.jar}. */
    private static final String BUILD_2_8_0B = "5b924094259574e291499a6416f4f4d12baeb264abac4c15b599155cc78ba9ea";

    public static final Adapter ADAPTER = new Adapter(ID, "Chocolate Quest Repoured", "cqrepoured",
            "mixins.structureabstractions.chocolatequest.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; "
                    + "dungeons placed with CQR's dungeon placer item or import command are unknown to the library; "
                    + "the Wall in the North's row and 4 blocks on each side are reserved from the first start with the wall on, and stay reserved; "
                    + "a rare chain of breaking plants can pass the recorded envelope", BUILD_2_8_0B)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.chocolatequest.ChocolateQuestEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.chocolatequest.ChocolateQuestHooks");

    private ChocolateQuestAdapter() {
    }
}
