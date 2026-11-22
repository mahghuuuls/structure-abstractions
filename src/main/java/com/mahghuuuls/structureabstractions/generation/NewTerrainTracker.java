package com.mahghuuuls.structureabstractions.generation;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Knows which chunks are new terrain: chunks generated while the library is active. Such a chunk
 * carries a tag in its saved data; a chunk read from disk without the tag was generated before
 * the library was installed, or while it was removed, and counts as pre-existing terrain.
 *
 * <p>Forge reads a saved chunk with {@link ChunkDataEvent.Load} before the chunk's
 * {@link ChunkEvent.Load}; a freshly generated chunk only gets {@link ChunkEvent.Load}. So a chunk
 * whose first event is {@code ChunkEvent.Load} was generated now. Server worlds only; the map
 * forgets a chunk once the game drops it.
 */
public final class NewTerrainTracker {

    /** Saved-data key on each new-terrain chunk. Owned here; nothing else reads it. */
    static final String TAG = "StructureAbstractionsNewTerrain";

    private final Map<Object, Boolean> newTerrain = new WeakHashMap<>();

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
