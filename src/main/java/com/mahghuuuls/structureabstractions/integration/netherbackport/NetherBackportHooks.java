package com.mahghuuuls.structureabstractions.integration.netherbackport;

import java.util.Collections;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureStart;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;

/** What the Mixins into Unseen's Nether Backport call. The Mixins only forward; the translation to the gate is here. */
public final class NetherBackportHooks {

    private NetherBackportHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(NetherBackportAdapter.ID);
    }

    /**
     * Called when all pieces of a bastion are laid out and none is built. Returns true when it must
     * not be built. A bastion that goes ahead is recorded before its first block, because it is
     * built in one step into land that may still populate.
     */
    public static boolean cancelBastion(World world, StructureStart bastion) {
        return AdapterHook.cancel(world, NetherBackportAdapter.ID,
                () -> "bastion of chunk " + bastion.getChunkPosX() + " " + bastion.getChunkPosZ(),
                () -> {
                    StructureBoundingBox b = bastion.getBoundingBox();
                    Box box = NetherBackportEnvelope.bastion(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
                    return new AdapterHook.Request(NetherBackportEnvelope.bastionKey(bastion.getChunkPosX(), bastion.getChunkPosZ(), box), box, Collections.emptyList());
                });
    }

    /** Called before the first block of a ruined portal of the Nether. It is only checked and never recorded. */
    public static boolean cancelPortal(World world, BlockPos pos) {
        return AdapterHook.cancel(world, NetherBackportAdapter.ID,
                () -> "ruined portal at " + pos.getX() + " " + pos.getY() + " " + pos.getZ(),
                () -> AdapterHook.Request.checkOnly(NetherBackportEnvelope.portalKey(pos.getX(), pos.getY(), pos.getZ()),
                        NetherBackportEnvelope.portal(pos.getX(), pos.getY(), pos.getZ())));
    }
}
