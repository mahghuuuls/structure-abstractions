package com.mahghuuuls.structureabstractions.generation;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Knows which land players have been near. A chunk gets a mark when the game sends it to a player,
 * when it leaves a player's view distance, and when it is saved while in one: the game sends a
 * chunk only once its neighbours exist, so the edge of new land is in view distance before
 * anybody sees it. The mark is saved in the same data as the chunk's blocks, so when a player's work in it
 * was saved, the mark was too. The game's own count of the time players spent near a chunk also
 * tells, and is all there is for land visited before the library had this mark; but the game
 * brings that count up to date only every 8,000 ticks and when the last player leaves.
 * Land that a tool or the game made with no player near has neither.
 * <p>
 * Server worlds only. The set forgets a chunk once the game drops it, and the game may save chunks
 * on another thread while the server stops.
 */
public final class VisitedLand {

    /** Saved-data key on each visited chunk. Owned here; nothing else reads it. */
    static final String TAG = "StructureAbstractionsVisited";

    private final Set<Object> marked = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** Watch: the chunk is sent to a player. UnWatch: it leaves the player's view distance, sent or not. */
    @SubscribeEvent
    public void onChunkWatch(ChunkWatchEvent event) {
        Chunk chunk = event.getChunkInstance();
        if (chunk != null && mark(chunk)) {
            // The game saves only chunks that changed.
            chunk.markDirty();
        }
    }

    @SubscribeEvent
    public void onChunkDataLoad(ChunkDataEvent.Load event) {
        if (!event.getWorld().isRemote) {
            readFromDisk(event.getChunk(), event.getData());
        }
    }

    @SubscribeEvent
    public void onChunkDataSave(ChunkDataEvent.Save event) {
        if (!event.getWorld().isRemote) {
            // The game changes its player map on the server thread only, and may save on another one while it stops.
            boolean near = event.getWorld().getMinecraftServer().isCallingFromMinecraftThread()
                    && inRange(event.getWorld(), event.getChunk().x, event.getChunk().z);
            save(event.getChunk(), event.getData(), near);
        }
    }

    void readFromDisk(Object chunk, NBTTagCompound data) {
        if (data.getBoolean(TAG)) {
            mark(chunk);
        }
    }

    /** @param inRange a player has the chunk in view distance now */
    void save(Object chunk, NBTTagCompound data, boolean inRange) {
        if (inRange) {
            mark(chunk);
        }
        if (isMarked(chunk)) {
            data.setBoolean(TAG, true);
        }
    }

    /** True when a player has the loaded chunk in view distance now or had it at an earlier time. A chunk that is not loaded is unknown and counts as visited. */
    boolean visited(World world, int chunkX, int chunkZ) {
        Chunk chunk = LoadedChunks.get(world, chunkX, chunkZ);
        return chunk == null || visited(chunk, chunk.getInhabitedTime(), inRange(world, chunkX, chunkZ));
    }

    private static boolean inRange(World world, int chunkX, int chunkZ) {
        return world instanceof WorldServer && ((WorldServer) world).getPlayerChunkMap().contains(chunkX, chunkZ);
    }

    /**
     * @param playerTime the game's count of the ticks players spent near the chunk
     * @param inRange    a player has the chunk in view distance now; it may not have been sent yet
     */
    boolean visited(Object chunk, long playerTime, boolean inRange) {
        return inRange || playerTime > 0 || isMarked(chunk);
    }

    /** Marks the chunk; true when it had no mark. */
    boolean mark(Object chunk) {
        return marked.add(chunk);
    }

    private boolean isMarked(Object chunk) {
        return marked.contains(chunk);
    }
}
