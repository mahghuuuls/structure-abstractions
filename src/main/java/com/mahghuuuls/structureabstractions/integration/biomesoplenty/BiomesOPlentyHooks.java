package com.mahghuuuls.structureabstractions.integration.biomesoplenty;

import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** What the Biomes O' Plenty Mixins call. The question is the one the library asks for the game's own lakes. */
public final class BiomesOPlentyHooks {

    private BiomesOPlentyHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(BiomesOPlentyAdapter.ID);
    }

    /**
     * Called when a generator of lakes is about to start in a chunk. Returns true when the chunk
     * must get none.
     *
     * @param corner the lowest corner of the chunk being decorated
     */
    public static boolean cancelLakes(World world, BlockPos corner) {
        return AdapterHook.keepLiquidOut(world, BiomesOPlentyAdapter.ID, "lakes", corner.getX() >> 4, corner.getZ() >> 4);
    }
}
