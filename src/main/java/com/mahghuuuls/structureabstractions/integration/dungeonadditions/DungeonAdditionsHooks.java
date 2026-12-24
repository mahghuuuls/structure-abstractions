package com.mahghuuuls.structureabstractions.integration.dungeonadditions;

import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureStart;

import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import com.mahghuuuls.structureabstractions.integration.PieceStructures;

/** What the Unseen's Dungeon Additions Mixin calls. The Mixin only forwards; the translation to the gate is in {@link PieceStructures}. */
public final class DungeonAdditionsHooks {

    private DungeonAdditionsHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(DungeonAdditionsAdapter.ID);
    }

    /**
     * Called when a structure is laid out and none of it is built. Returns true when it must not
     * be built. One that goes ahead is recorded before its first block.
     *
     * @param kind which of the mod's structures it is: the name of its generator class
     */
    public static boolean cancelStructure(World world, String kind, StructureStart start) {
        return AdapterHook.cancel(world, DungeonAdditionsAdapter.ID,
                () -> kind + " of chunk " + start.getChunkPosX() + " " + start.getChunkPosZ(),
                () -> PieceStructures.request(kind, start));
    }
}
