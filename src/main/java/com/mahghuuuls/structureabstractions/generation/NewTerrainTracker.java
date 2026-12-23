package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Knows which chunks are new terrain: chunks generated while the library is active. Such a chunk
 * carries a tag in its saved data; a chunk read from disk without the tag was generated before
 * the library was installed, or while it was removed, and counts as pre-existing terrain.
 *
 * <p>Forge reads a saved chunk with {@link ChunkDataEvent.Load} before the chunk's
 * {@link ChunkEvent.Load}; a freshly generated chunk only gets {@link ChunkEvent.Load}. So a chunk
 * whose first event is {@code ChunkEvent.Load} was generated now. Server worlds only; the map
 * forgets a chunk once the game drops it.
 *
 * <p>It also knows which chunks the game is populating now. There can be several: when a feature
 * of one chunk touches a chunk that does not exist yet, the game makes that one, and populates what
 * is ready, inside the first population. The game posts its event for the end of a population
 * before its last features in the Nether, so a population ends here when the library's own
 * generator runs for the chunk ({@link #populationDone}), or with the tick.
 */
public final class NewTerrainTracker {

    /** Saved-data key on each new-terrain chunk. Owned here; nothing else reads it. */
    static final String TAG = "StructureAbstractionsNewTerrain";

    private final GenerationStats stats;
    private final Map<Object, Boolean> newTerrain = new WeakHashMap<>();
    /** The chunks being populated, by dimension, in the order they started. */
    private final Map<Integer, List<ChunkPos>> populating = new HashMap<>();

    public NewTerrainTracker(GenerationStats stats) {
        this.stats = stats;
    }

    @SubscribeEvent
    public void onPopulateStart(PopulateChunkEvent.Pre event) {
        if (!event.getWorld().isRemote) {
            populationStarted(event.getWorld().provider.getDimension(), event.getChunkX(), event.getChunkZ());
        }
    }

    /** No population lasts beyond its tick: one that is still here failed, or its generator never came to the library's. */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            forgetPopulations();
        }
    }

    public void forgetPopulations() {
        populating.clear();
        stats.populationsRunning(0);
    }

    private void tellStats() {
        int running = 0;
        for (List<ChunkPos> open : populating.values()) {
            running += open.size();
        }
        stats.populationsRunning(running);
    }

    void populationStarted(int dimension, int chunkX, int chunkZ) {
        populating.computeIfAbsent(dimension, d -> new ArrayList<>()).add(new ChunkPos(chunkX, chunkZ));
        tellStats();
    }

    /** The game's own features of the chunk are done. */
    void populationDone(int dimension, int chunkX, int chunkZ) {
        List<ChunkPos> open = populating.get(dimension);
        if (open != null) {
            open.removeIf(c -> c.x == chunkX && c.z == chunkZ);
            tellStats();
        }
    }

    /** The chunks whose population has started and whose own features are not done. */
    List<ChunkPos> populating(int dimension) {
        return populating.getOrDefault(dimension, java.util.Collections.emptyList());
    }

    @SubscribeEvent
    public void onChunkDataLoad(ChunkDataEvent.Load event) {
        if (!event.getWorld().isRemote) {
            readFromDisk(event.getChunk(), event.getData().getBoolean(TAG));
        }
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!event.getWorld().isRemote) {
            loaded(event.getChunk());
        }
    }

    @SubscribeEvent
    public void onChunkDataSave(ChunkDataEvent.Save event) {
        if (!event.getWorld().isRemote && isNew(event.getChunk())) {
            event.getData().setBoolean(TAG, true);
        }
    }

    /** True when the chunk was generated while the library was active. An unknown chunk is not. */
    public boolean isNew(Chunk chunk) {
        return isNewKey(chunk);
    }

    void readFromDisk(Object chunk, boolean tagged) {
        newTerrain.put(chunk, tagged);
    }

    void loaded(Object chunk) {
        // A chunk read from disk already has its answer; only a freshly generated one is added here.
        newTerrain.putIfAbsent(chunk, Boolean.TRUE);
    }

    boolean isNewKey(Object chunk) {
        return Boolean.TRUE.equals(newTerrain.get(chunk));
    }
}
