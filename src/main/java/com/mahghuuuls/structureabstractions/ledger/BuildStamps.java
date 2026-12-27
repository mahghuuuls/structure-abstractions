package com.mahghuuuls.structureabstractions.ledger;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.RegionFileCache;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Proves after a restart that the finished build of a requested placement was saved. The moment
 * the build is complete, each of its chunks gets a stamp: the placement's id with its random
 * token. The game saves the stamp in the same data as the chunk's blocks, so a stamp on the disk
 * means that those are the blocks of the finished build or a later state of them. When every
 * chunk of the placement has its stamp on the disk, the build was finished and saved; when one
 * has not, nothing is known. Only {@link #complete} sets a stamp.
 * <p>
 * The game may save chunks on another thread while the server thread still builds, as after
 * Ctrl+C on a dedicated server. The copy of a chunk made there could hold the stamp of a build
 * that finished during the copy and blocks from before it. So that thread saves a stamp only when
 * it was set some seconds before, far longer than one copy takes.
 */
public final class BuildStamps {

    /** Saved-data key on each stamped chunk. Owned here; nothing else reads it. */
    static final String TAG = "StructureAbstractionsBuilds";

    /** Far longer than the game needs to copy one chunk for its save. What was set so long ago is whole in a copy that another thread than the server's makes. */
    public static final long SETTLED_NANOS = TimeUnit.SECONDS.toNanos(10);

    private static final class Stamp {
        final long token;
        /** When it was set, or null for one read from the disk. */
        @Nullable
        final Long set;

        Stamp(long token, @Nullable Long set) {
            this.token = token;
            this.set = set;
        }
    }

    /** The saved data of a chunk, read without loading the chunk. */
    interface SavedChunks {
        /** The chunk's data as it is on the disk, or null when the chunk is not saved. */
        @Nullable
        NBTTagCompound read(int chunkX, int chunkZ) throws IOException;
    }

    /** By chunk object, then placement id. Locked, as two threads may save chunks. The map forgets a chunk once the game drops it. */
    private final Map<Object, Map<Long, Stamp>> stamps = new WeakHashMap<>();
    private final LongSupplier clock;

    public BuildStamps() {
        this(System::nanoTime);
    }

    BuildStamps(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Completes a placement whose last block is written. For a requested one its chunks are
     * stamped too, before anything else can happen to them, and the game is told to save them.
     */
    public void complete(World world, PlacementLedger ledger, Placement placement) {
        complete(ledger, placement, at -> {
            Chunk chunk = LoadedChunks.get(world, at.x, at.z);
            if (chunk != null) {
                stamp(chunk, placement);
                chunk.markDirty();
            }
        });
    }

    /** The order counts: completing the placement may draw the token that the stamps then carry. */
    static void complete(PlacementLedger ledger, Placement placement, Consumer<ChunkPos> stampChunk) {
        ledger.setState(placement, PlacementState.COMPLETED, "");
        if (placement.request() != null) {
            chunksOf(placement).forEach(stampChunk);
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
            MinecraftServer server = event.getWorld().getMinecraftServer();
            save(event.getChunk(), event.getData(), server != null && server.isCallingFromMinecraftThread());
        }
    }

    synchronized void stamp(Object chunk, Placement placement) {
        stamps.computeIfAbsent(chunk, c -> new HashMap<>()).put(placement.id(), new Stamp(placement.request().token(), clock.getAsLong()));
    }

    synchronized void readFromDisk(Object chunk, NBTTagCompound data) {
        NBTTagCompound saved = data.getCompoundTag(TAG);
        for (String id : saved.getKeySet()) {
            stamps.computeIfAbsent(chunk, c -> new HashMap<>()).put(Long.parseLong(id), new Stamp(saved.getLong(id), null));
        }
    }

    synchronized void save(Object chunk, NBTTagCompound data, boolean onServerThread) {
        Map<Long, Stamp> here = stamps.get(chunk);
        if (here == null) {
            return;
        }
        NBTTagCompound out = new NBTTagCompound();
        for (Map.Entry<Long, Stamp> e : here.entrySet()) {
            Stamp stamp = e.getValue();
            if (onServerThread || stamp.set == null || clock.getAsLong() - stamp.set >= SETTLED_NANOS) {
                out.setLong(Long.toString(e.getKey()), stamp.token);
            }
        }
        if (!out.isEmpty()) {
            data.setTag(TAG, out);
        }
    }

    /** Whether the finished build of a requested placement is in the world's region files. Loads no chunk and makes no file. */
    static boolean saved(World world, Placement placement) {
        File folder = ((WorldServer) world).getChunkSaveLocation();
        return saved(placement, (chunkX, chunkZ) -> {
            // Asked first, as opening a region file that does not exist makes an empty one.
            if (!RegionFileCache.chunkExists(folder, chunkX, chunkZ)) {
                return null;
            }
            try (DataInputStream in = RegionFileCache.getChunkInputStream(folder, chunkX, chunkZ)) {
                return in == null ? null : CompressedStreamTools.read(in);
            }
        });
    }

    static boolean saved(Placement placement, SavedChunks chunks) {
        String id = Long.toString(placement.id());
        try {
            for (ChunkPos at : chunksOf(placement)) {
                NBTTagCompound data = chunks.read(at.x, at.z);
                NBTTagCompound here = data == null ? null : data.getCompoundTag(TAG);
                if (here == null || !here.hasKey(id) || here.getLong(id) != placement.request().token()) {
                    return false;
                }
            }
            return true;
        } catch (IOException | RuntimeException e) {
            // A chunk that cannot be read proves nothing.
            return false;
        }
    }

    /** The chunks with a block the placement occupies or changes. */
    static Set<ChunkPos> chunksOf(Placement placement) {
        Set<ChunkPos> out = new LinkedHashSet<>();
        for (Box box : placement.occupied().boxes()) {
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                    out.add(new ChunkPos(cx, cz));
                }
            }
        }
        return out;
    }
}
