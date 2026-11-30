package com.mahghuuuls.structureabstractions.integration.ancientwarfare;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Ancient Warfare 2 adapter: its verified build, Mixin configuration and promise. */
public final class AncientWarfareAdapter {

    public static final String ID = "ancientwarfare";

    /** Ancient Warfare 2: Tweaked 2.9.20, {@code ancientwarfare-1.12.2-2.9.20.jar}. */
    private static final String BUILD_2_9_20 = "978df201769377420f0585820437dd6a99140ebc54ea0e9efbbac894b43e7754";

    public static final Adapter ADAPTER = new Adapter(ID, "Ancient Warfare 2", "ancientwarfarestructure",
            "mixins.structureabstractions.ancientwarfare.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; towns included; "
                    + "Ancient Warfare 2's own forced chunk generation remains; a rare liquid cascade can pass the recorded envelope; "
                    + "with library placements Ancient Warfare 2 can generate much more terrain and need more memory", BUILD_2_9_20)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.ancientwarfare.AncientWarfareEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.ancientwarfare.AncientWarfareHooks");

    private AncientWarfareAdapter() {
    }
}
