package com.mahghuuuls.structureabstractions.integration.rexs;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Rex's Additional Structures adapter: its verified build, Mixin configuration and promise. */
public final class RexsAdapter {

    public static final String ID = "rexs";

    /** Rex's Additional Structures 2.5.0, {@code Rex's-AdditionalStructures-1.12.x(v.2.5.0).jar} (DEPREF-008). */
    private static final String BUILD_2_5_0 = "e67d245d68db8c8e292f08ee078ad1e5190ae292d014833784142849de499694";

    public static final Adapter ADAPTER = new Adapter(ID, "Rex's Additional Structures", "additionalstructures",
            "mixins.structureabstractions.rexs.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library", BUILD_2_5_0)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.rexs.RexsEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.rexs.RexsHooks");

    private RexsAdapter() {
    }
}
