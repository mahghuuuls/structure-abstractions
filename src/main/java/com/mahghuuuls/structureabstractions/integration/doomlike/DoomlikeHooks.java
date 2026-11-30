package com.mahghuuuls.structureabstractions.integration.doomlike;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import jaredbgreat.dldungeons.pieces.entrances.AbstractEntrance;
import jaredbgreat.dldungeons.pieces.entrances.TopRoom;
import jaredbgreat.dldungeons.planner.Dungeon;
import jaredbgreat.dldungeons.planner.mapping.ChunkFeatures;
import jaredbgreat.dldungeons.planner.mapping.MapMatrix;

/** What the Doomlike Dungeons Mixins call. The Mixins only forward; the translation to the gate is here. */
public final class DoomlikeHooks {

    private DoomlikeHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(DoomlikeAdapter.ID);
    }

    /**
     * Called before Doomlike Dungeons builds one chunk's part of a planned dungeon. Returns true
     * when that part must not be built. The gate keeps its first answer for the plan, so every part
     * of the same plan follows it. A chunk outside the dungeon has nothing to decide.
     *
     * @param entrance reads a chunk's planned entrance, or null
     */
    public static boolean cancelChunk(MapMatrix map, Dungeon dungeon, int chunkX, int chunkZ,
                                      Function<ChunkFeatures, AbstractEntrance> entrance) {
        return AdapterHook.cancel(() -> map.world, DoomlikeAdapter.ID,
                () -> "dungeon at chunk " + map.chunkX + " " + map.chunkZ + ", part in chunk " + chunkX + " " + chunkZ,
                () -> {
                    int chunks = dungeon.size.chunkWidth;
                    if (chunkX < map.lowCX || chunkX >= map.lowCX + chunks || chunkZ < map.lowCZ || chunkZ >= map.lowCZ + chunks) {
                        return null;
                    }
                    int width = dungeon.size.width;
                    List<int[]> areas = new ArrayList<>();
                    areas.add(DoomlikeEnvelope.grid(map.shiftX, map.shiftZ, width));
                    List<Box> entrances = new ArrayList<>();
                    for (ChunkFeatures[] row : map.features) {
                        for (ChunkFeatures features : row) {
                            AbstractEntrance e = features == null ? null : entrance.apply(features);
                            if (e == null) {
                                continue;
                            }
                            int[] area = DoomlikeEnvelope.entrance(DoomlikeEnvelope.entranceWorld(e.x, map.chunkX, width),
                                    DoomlikeEnvelope.entranceWorld(e.z, map.chunkZ, width), e instanceof TopRoom);
                            areas.add(area);
                            entrances.add(DoomlikeEnvelope.entranceBox(area));
                        }
                    }
                    String theme = dungeon.theme == null ? "none" : dungeon.theme.name;
                    return new AdapterHook.Request(DoomlikeEnvelope.key(map.chunkX, map.chunkZ, chunks, theme), DoomlikeEnvelope.of(areas), entrances);
                });
    }
}
