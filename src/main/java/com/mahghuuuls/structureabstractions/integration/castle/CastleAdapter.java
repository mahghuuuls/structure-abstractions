package com.mahghuuuls.structureabstractions.integration.castle;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Castle Dungeons adapter: its verified build, Mixin configuration and promise. */
public final class CastleAdapter {

    public static final String ID = "castle";

    /** Castle Dungeons 2.2p1, {@code castle_dungeons-2.2p1-1.12.2-forge.jar}. */
    private static final String BUILD_2_2P1 = "5c8cce266eeff4727fac61a2be2ff5f3d9629ed0257cc56f939d57d157c8836d";

    public static final Adapter ADAPTER = new Adapter(ID, "Castle Dungeons", "castle_dungeons",
            "mixins.structureabstractions.castle.json", "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; "
                    + "Castle Dungeons' own reach into chunks up to 2 away remains; "
                    + "a rare chain of breaking plants can pass the recorded envelope", BUILD_2_2P1)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.castle.CastleEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.castle.CastleHooks");

    private CastleAdapter() {
    }
}
