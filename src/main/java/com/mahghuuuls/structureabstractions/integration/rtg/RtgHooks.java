package com.mahghuuuls.structureabstractions.integration.rtg;

import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

/** What the RTG Mixin calls. The Mixin only forwards; the question is the one the library asks for the game's own springs. */
public final class RtgHooks {

    private RtgHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(RtgAdapter.ID);
    }

    /** Called when RTG is about to make the springs of a chunk. Returns true when it must make none. */
    public static boolean cancelSprings(World world, ChunkPos chunk) {
        return AdapterHook.keepSpringsOut(world, RtgAdapter.ID, chunk.x, chunk.z);
    }
}
