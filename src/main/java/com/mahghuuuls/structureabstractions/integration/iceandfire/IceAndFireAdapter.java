package com.mahghuuuls.structureabstractions.integration.iceandfire;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Ice and Fire: RotN Edition adapter: its verified build, Mixin configuration and promise. */
public final class IceAndFireAdapter {

    public static final String ID = "iceandfire";

    /** Ice and Fire: RotN Edition 2.1.0, {@code Ice-and-Fire-2.1.0.jar}. */
    private static final String BUILD_2_1_0 = "17f2f99ad9f99cf5be1c171a1b37d5ce70b454d7cca10c9c4891e9a8550b7d1a";

    public static final Adapter ADAPTER = new Adapter(ID, "Ice and Fire", "iceandfire",
            "mixins.structureabstractions.iceandfire.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; "
                    + "dragon dens and myrmex hives are decided on their largest possible size, so many are cancelled near library placements; "
                    + "a myrmex hive holds its largest possible size while it builds, then only what it built, and an entrance tunnel climbing more than 64 blocks can pass that largest size; "
                    + "Ice and Fire's structure locator can still point at a dragon den, myrmex hive or pixie village the library cancelled; "
                    + "a rare liquid flow or chain of reacting blocks can pass the recorded envelope; "
                    + "dragons breaking blocks later is not generation and is not covered", BUILD_2_1_0)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks");

    private IceAndFireAdapter() {
    }
}
