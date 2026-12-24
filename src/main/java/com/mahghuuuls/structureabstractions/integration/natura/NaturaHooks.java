package com.mahghuuuls.structureabstractions.integration.natura;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import com.mahghuuuls.structureabstractions.integration.AdapterHook;

/** What the Natura Mixin calls. The Mixin only forwards; the translation to the gate is here. */
public final class NaturaHooks {

    private NaturaHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(NaturaAdapter.ID);
    }

    /**
     * Called when world generation is about to plant a redwood, before its first block. Returns
     * true when the tree must not be planted. It is only checked and never recorded: a tree is no
     * structure, and a trunk that stands first is high ground for all but underground types. A tree
     * from a sapling is a player's own and is never asked about.
     */
    public static boolean cancelRedwood(World world, BlockPos trunk, boolean fromSapling) {
        return !fromSapling && AdapterHook.cancel(world, NaturaAdapter.ID,
                () -> "redwood at " + trunk.getX() + " " + trunk.getZ(),
                () -> AdapterHook.Request.checkOnly(RedwoodReach.key(trunk.getX(), trunk.getZ()), RedwoodReach.of(trunk.getX(), trunk.getZ())));
    }
}
