package com.mahghuuuls.structureabstractions.integration.chocolatequest;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import team.cqr.cqrepoured.config.CQRConfig;
import team.cqr.cqrepoured.world.structure.generation.DungeonDataManager;
import team.cqr.cqrepoured.world.structure.generation.generation.GeneratableDungeon;
import team.cqr.cqrepoured.world.structure.generation.generation.part.BlockDungeonPart;
import team.cqr.cqrepoured.world.structure.generation.generation.part.CoverDungeonPart;
import team.cqr.cqrepoured.world.structure.generation.generation.part.EntityDungeonPart;
import team.cqr.cqrepoured.world.structure.generation.generation.part.IDungeonPart;
import team.cqr.cqrepoured.world.structure.generation.generation.part.PlateauDungeonPart;

/** What the Chocolate Quest Repoured Mixins call. The Mixins only forward; the translation to the gate is here. */
public final class ChocolateQuestHooks {

    private ChocolateQuestHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(ChocolateQuestAdapter.ID);
    }

    /**
     * Called when CQR is about to record and build a structure, before its first block write.
     * Returns true when the structure must not generate. Only world generation is asked about: a
     * structure a player places with CQR's dungeon placer item or import command (both use the
     * placer spawn type) goes ahead unasked. A part of an unknown kind is an error, which turns the
     * adapter off and lets CQR continue; a structure without a block has nothing to decide.
     *
     * @param spawnType how CQR came to build it
     * @param parts     reads the structure's parts
     * @param wallSize reads a plateau part's wall size
     */
    public static boolean cancelStructure(World world, GeneratableDungeon dungeon, DungeonDataManager.DungeonSpawnType spawnType,
                                          Supplier<List<IDungeonPart>> parts, ToIntFunction<PlateauDungeonPart> wallSize) {
        if (!active() || spawnType == DungeonDataManager.DungeonSpawnType.DUNGEON_PLACER_ITEM) {
            return false;
        }
        return AdapterHook.cancel(world, ChocolateQuestAdapter.ID,
                () -> "structure " + dungeon.getDungeonName() + " at " + dungeon.getPos(),
                () -> {
                    List<int[]> areas = new ArrayList<>();
                    for (IDungeonPart part : parts.get()) {
                        if (part instanceof BlockDungeonPart) {
                            BlockPos min = ((BlockDungeonPart) part).minPos();
                            BlockPos max = ((BlockDungeonPart) part).maxPos();
                            if (min.getX() <= max.getX()) {
                                areas.add(ChocolateQuestEnvelope.blocks(min.getX(), min.getZ(), max.getX(), max.getZ()));
                            }
                        } else if (part instanceof PlateauDungeonPart) {
                            PlateauDungeonPart p = (PlateauDungeonPart) part;
                            areas.add(ChocolateQuestEnvelope.plateau(p.getStartX(), p.getStartZ(), p.getEndX(), p.getEndZ(), wallSize.applyAsInt(p)));
                        } else if (part instanceof CoverDungeonPart) {
                            CoverDungeonPart c = (CoverDungeonPart) part;
                            areas.add(ChocolateQuestEnvelope.cover(c.getStartX(), c.getStartZ(), c.getEndX(), c.getEndZ()));
                        } else if (!(part instanceof EntityDungeonPart)) {
                            throw new IllegalStateException("unknown part kind " + part.getClass().getName());
                        }
                    }
                    Box envelope = ChocolateQuestEnvelope.of(areas);
                    if (envelope == null) {
                        return null;
                    }
                    BlockPos pos = dungeon.getPos();
                    return new AdapterHook.Request(ChocolateQuestEnvelope.key(dungeon.getDungeonName(), pos.getX(), pos.getY(), pos.getZ()),
                            envelope, Collections.emptyList());
                });
    }

    /**
     * Called when CQR has set up a loaded world. In the overworld, while CQR's wall is on, asks the
     * gate once for the Wall band, so library placements keep away from it from the start. The
     * answer is saved, so later loads reuse it.
     */
    public static void reserveWall(World world) {
        // Two plain fields of CQR's loaded config, read once the adapter is on but before the guard: with the wall off the gate
        // is not asked at all (inside the guard a null request would do the same, but the developer failure switch,
        // which fails the first guarded call, would then always fail here instead of at a structure).
        if (!active() || world.provider.getDimension() != 0 || !CQRConfig.wall.enabled || CQRConfig.wall.distance <= 0) {
            return;
        }
        int distance = CQRConfig.wall.distance;
        AdapterHook.cancel(world, ChocolateQuestAdapter.ID, () -> "the Wall in the North's band",
                () -> new AdapterHook.Request(ChocolateQuestEnvelope.wallKey(distance), ChocolateQuestEnvelope.wallBand(distance),
                        Collections.emptyList()));
    }
}
