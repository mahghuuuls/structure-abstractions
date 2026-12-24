package com.mahghuuuls.structureabstractions.integration.netherbackport;

import com.mahghuuuls.structureabstractions.integration.Adapter;

/** The Unseen's Nether Backport adapter: its verified build, Mixin configuration and promise. */
public final class NetherBackportAdapter {

    public static final String ID = "netherbackport";

    /** Unseen's Nether Backport 0.9, {@code unseens-nether-backport-0.9.jar}. */
    private static final String BUILD_0_9 = "0e33279ffe83da7ff18e19c01fa17cf31eb66873f9676a9164a4c0cf58f08490";

    public static final Adapter ADAPTER = new Adapter(ID, "Unseen's Nether Backport", "nb",
            "mixins.structureabstractions.netherbackport.json", "Prevent", "Avoid",
            "Bastions, and the ruined portals of the Nether, which are only checked; its ruined portals of the overworld and its plants and basalt are not covered",
            BUILD_0_9)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.netherbackport.NetherBackportEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.netherbackport.NetherBackportHooks");

    private NetherBackportAdapter() {
    }
}
