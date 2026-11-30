package com.mahghuuuls.structureabstractions.integration.recurrentcomplex;

import com.mahghuuuls.structureabstractions.integration.Adapter;

import net.minecraftforge.common.MinecraftForge;

/**
 * The Recurrent Complex adapter: its verified build, its event handlers and its promise. It needs
 * no Mixin: Recurrent Complex posts an event it lets handlers cancel before a structure's first
 * block, and one when a structure starts.
 */
public final class RecurrentComplexAdapter {

    public static final String ID = "recurrentcomplex";

    /** Recurrent Complex 1.4.8.7, {@code RecurrentComplex-1.4.8.7.jar}. */
    private static final String BUILD_1_4_8_7 = "f0019fd07cfea901c2e52da75064d24195d23ce730cee2d1c4789fb6473a8819";

    public static final Adapter ADAPTER = new Adapter(ID, "Recurrent Complex", "reccomplex",
            RecurrentComplexAdapter::startEvents, "Prevent", "Avoid",
            "Structures generated before the adapter was active are unknown to the library; "
                    + "static and child structures cannot be cancelled: they are recorded, and reported when they hit a library placement; "
                    + "trees, big mushrooms and cacti it grows in place of vanilla ones are not recorded, like vanilla ones, and are cancelled only where their box and reach would meet a library placement, so a chain of leaves they clear can, rarely, reach one; "
                    + "parts a structure's world scripts build without a name are not seen, and commands they run can change blocks outside the recorded envelope; "
                    + "a structure built at once, not chunk by chunk (such as by a command), can clear a chain of floating leaves or logs past its envelope", BUILD_1_4_8_7)
            .withHookClasses(
                    "com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexEnvelope",
                    "com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexEvents",
                    "com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexHooks");

    private RecurrentComplexAdapter() {
    }

    /** Runs only when the adapter is active, so Recurrent Complex's classes load only then. */
    private static void startEvents() {
        MinecraftForge.EVENT_BUS.register(new RecurrentComplexEvents());
    }
}
