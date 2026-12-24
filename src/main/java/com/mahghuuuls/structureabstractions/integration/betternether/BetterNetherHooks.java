package com.mahghuuuls.structureabstractions.integration.betternether;

import java.util.Collections;
import java.util.function.Supplier;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import paulevs.betternether.structures.city.BigStructureCity;

/** What the BetterNether Mixins call. The Mixins only forward; the translation to the gate is here. */
public final class BetterNetherHooks {

    private BetterNetherHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(BetterNetherAdapter.ID);
    }

    /**
     * Called for every city the mod knows and every chunk that populates, before the city writes
     * into that chunk. The first call comes right after the city was laid out, so it is decided
     * before its first block, and the saved answer is given again afterwards, also after a
     * restart. Returns true when the city must not write.
     *
     * @param chunks the chunks the city reaches: least x and z, greatest x and z
     * @param begun  whether the city has written into a chunk already. One that did so before the
     *               library had an answer for it is recorded and goes on, or half a city would stay.
     */
    public static boolean cancelCity(World world, BigStructureCity city, int[] chunks, boolean begun) {
        Supplier<String> input = () -> "city around chunk " + city.getChunkX() + " " + city.getChunkZ();
        AdapterHook.Translation request = () -> new AdapterHook.Request(BetterNetherEnvelope.cityKey(city.getChunkX(), city.getChunkZ()),
                BetterNetherEnvelope.city(chunks[0], chunks[1], chunks[2], chunks[3]), Collections.emptyList());
        if (begun) {
            AdapterHook.record(world, BetterNetherAdapter.ID, input, request);
        }
        return AdapterHook.cancel(world, BetterNetherAdapter.ID, input, request);
    }

    /** The blocks a biome changes in one column to lay its surface: the highest and up to two below it, and one more to be safe. */
    private static final int SURFACE_DEPTH = 4;

    /** Called for each block that the mod removes to smooth a chunk. Returns true when it is the ground of a placement and must stay. */
    public static boolean keepBlock(World world, BlockPos pos) {
        return AdapterHook.keepGround(world, BetterNetherAdapter.ID, pos, 1);
    }

    /** Called for each column whose surface the mod is about to lay, from its highest block. Returns true when it is the ground of a placement and must stay. */
    public static boolean keepSurface(World world, BlockPos pos) {
        return AdapterHook.keepGround(world, BetterNetherAdapter.ID, pos, SURFACE_DEPTH);
    }

    /**
     * Called before the first block of a small building or an altar. Returns true when it must not
     * be built. It is only checked and never recorded, because it takes one spot of many.
     */
    public static boolean cancelBuilding(World world, BlockPos pos) {
        return AdapterHook.cancel(world, BetterNetherAdapter.ID,
                () -> "building at " + pos.getX() + " " + pos.getY() + " " + pos.getZ(),
                () -> AdapterHook.Request.checkOnly(BetterNetherEnvelope.buildingKey(pos.getX(), pos.getY(), pos.getZ()),
                        BetterNetherEnvelope.building(pos.getX(), pos.getY(), pos.getZ())));
    }
}
