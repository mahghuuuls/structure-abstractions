package com.mahghuuuls.structureabstractions.generation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;

/**
 * The ground of chunks for the large and underground checks. A loaded chunk is read as it is. A
 * chunk that is not generated yet is previewed: the dimension's own chunk generator makes a
 * scratch chunk, which is summarized and dropped; it is never added to the chunk provider, saved
 * or populated, and no world chunk is loaded or generated for it. A chunk that exists in the save
 * but is not loaded is not read. Previews are kept in a small cache per world, since the same
 * chunk is asked for by many candidates.
 * <p>
 * A sky candidate needs only the outline of the land ({@link ChunkOutline}). Where the dimension
 * uses the game's own overworld generator that is made without the scratch chunk ({@link LandShape}).
 * <p>
 * Side effect, by design: making a scratch chunk lets the world's vanilla structure generators
 * record the structure starts near it, as they would when the chunk is really generated; they
 * are saved with the world's structure data. Previews run only on the server thread.
 */
public final class TerrainPreview {

    /** Where a summary came from, or why there is none; the reason is the rejection reason name a candidate gets. */
    enum Kind {
        REAL(null),
        PREVIEW(null),
        UNKNOWN_AGE("old terrain"),
        FAILED("terrain");

        @Nullable
        final String reason;

        Kind(@Nullable String reason) {
            this.reason = reason;
        }
    }

    /** A summary or an outline, whichever was asked for, or the reason there is none. */
    static final class Result {
        final Kind kind;
        @Nullable
        final ChunkSummary summary;
        @Nullable
        final ChunkOutline outline;

        Result(Kind kind, @Nullable ChunkSummary summary) {
            this(kind, summary, null);
        }

        Result(Kind kind, @Nullable ChunkSummary summary, @Nullable ChunkOutline outline) {
            this.kind = kind;
            this.summary = summary;
            this.outline = outline;
        }
    }

    /** What the preview needs from a world; a test can stand in for it. */
    interface Chunks {
        boolean onServerThread();

        /** The summary of a loaded chunk, read without changing its state, or null when it is not loaded. */
        @Nullable
        ChunkSummary loaded(int chunkX, int chunkZ);

        /** True when the chunk is loaded or exists in the save; reads no blocks. */
        boolean saved(int chunkX, int chunkZ);

        /** A scratch chunk from the world's chunk generator, summarized. */
        ChunkSummary generate(int chunkX, int chunkZ);

        /** The outline of a chunk made without a scratch chunk, or null when this generator needs one. */
        @Nullable
        ChunkOutline shape(int chunkX, int chunkZ);
    }

    /** Previews kept per world, about 32 KB each: enough for a candidate and its rivals of up to 64 columns, and for wider ones. */
    private static final int CACHE_SIZE = 256;
    private static final int WIDE_CACHE_SIZE = 1024;
    private static final int WIDE = 64;

    private final int cacheSize;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final Map<Object, Map<Long, ChunkSummary>> cache = new WeakHashMap<>();
    private final Map<Object, Map<Long, ChunkOutline>> outlines = new WeakHashMap<>();

    /** @param largestSide the larger side of the widest structure type that can be placed, in columns */
    public TerrainPreview(GenerationStats stats, DiagnosticLog log, int largestSide) {
        this.cacheSize = largestSide > WIDE ? WIDE_CACHE_SIZE : CACHE_SIZE;
        this.stats = stats;
        this.log = log;
    }

    /** The chunk's summary: real when loaded, a preview when not generated, none otherwise. */
    Result summary(World world, int chunkX, int chunkZ) {
        return summary(world, chunks(world), chunkX, chunkZ);
    }

    synchronized Result summary(Object owner, @Nullable Chunks chunks, int chunkX, int chunkZ) {
        if (chunks == null || !chunks.onServerThread()) {
            return new Result(Kind.FAILED, null);
        }
        ChunkSummary loaded = chunks.loaded(chunkX, chunkZ);
        if (loaded != null) {
            return new Result(Kind.REAL, loaded);
        }
        if (chunks.saved(chunkX, chunkZ)) {
            return new Result(Kind.UNKNOWN_AGE, null);
        }
        Map<Long, ChunkSummary> previews = cache.computeIfAbsent(owner, w -> bounded());
        long key = ChunkPos.asLong(chunkX, chunkZ);
        ChunkSummary cached = previews.get(key);
        if (cached != null) {
            return new Result(Kind.PREVIEW, cached);
        }
        ChunkSummary fresh = preview(chunks::generate, chunkX, chunkZ);
        if (fresh == null) {
            return new Result(Kind.FAILED, null);
        }
        previews.put(key, fresh);
        return new Result(Kind.PREVIEW, fresh);
    }

    /** The chunk's outline: a preview when it is not generated, none otherwise; the caller reads a loaded chunk itself. */
    Result outline(World world, int chunkX, int chunkZ) {
        return outline(world, chunks(world), chunkX, chunkZ);
    }

    synchronized Result outline(Object owner, @Nullable Chunks chunks, int chunkX, int chunkZ) {
        if (chunks == null || !chunks.onServerThread()) {
            return new Result(Kind.FAILED, null);
        }
        if (chunks.saved(chunkX, chunkZ)) {
            return new Result(Kind.UNKNOWN_AGE, null);
        }
        Map<Long, ChunkOutline> known = outlines.computeIfAbsent(owner, w -> bounded());
        long key = ChunkPos.asLong(chunkX, chunkZ);
        ChunkOutline outline = known.get(key);
        if (outline == null) {
            Map<Long, ChunkSummary> previews = cache.get(owner);
            ChunkSummary whole = previews == null ? null : previews.get(key);
            outline = whole != null ? whole.outline() : preview(chunks::shape, chunkX, chunkZ);
            if (outline == null) {
                // This generator makes whole chunks only, or its short way failed.
                Result full = summary(owner, chunks, chunkX, chunkZ);
                if (full.summary == null) {
                    return full;
                }
                outline = full.summary.outline();
            }
            known.put(key, outline);
        }
        return new Result(Kind.PREVIEW, null, outline);
    }

    /**
     * Makes the starts of vanilla structures around the columns known, as {@link Terrain#knowStarts}
     * says: a chunk that exists had its starts recorded when it was made, for any other a scratch
     * chunk is made here. Null when it is done, or why it could not be.
     */
    @Nullable
    String knowStarts(World world, Box columns) {
        return knowStarts(world, chunks(world), columns);
    }

    @Nullable
    String knowStarts(Object owner, @Nullable Chunks chunks, Box columns) {
        if (chunks == null || !chunks.onServerThread()) {
            return "the vanilla structures around the spot are not known here";
        }
        for (int cx : VanillaStructureIndex.recorders(columns.minX() >> 4, columns.maxX() >> 4)) {
            for (int cz : VanillaStructureIndex.recorders(columns.minZ() >> 4, columns.maxZ() >> 4)) {
                if (!chunks.saved(cx, cz) && summary(owner, chunks, cx, cz).kind == Kind.FAILED) {
                    return "the vanilla structures around chunk " + cx + " " + cz + " are not known";
                }
            }
        }
        return null;
    }

    private <T> Map<Long, T> bounded() {
        return new LinkedHashMap<Long, T>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, T> eldest) {
                return size() > cacheSize;
            }
        };
    }

    /**
     * A new preview of a chunk that is not generated, or null when it is generated, the generator
     * failed or the caller is not on the server thread. Not cached; the preview check compares it
     * with the chunk once the game really generates it.
     */
    @Nullable
    ChunkSummary previewNow(World world, int chunkX, int chunkZ) {
        return previewNow(chunks(world), chunkX, chunkZ);
    }

    @Nullable
    synchronized ChunkSummary previewNow(@Nullable Chunks chunks, int chunkX, int chunkZ) {
        if (chunks == null || !chunks.onServerThread() || chunks.loaded(chunkX, chunkZ) != null || chunks.saved(chunkX, chunkZ)) {
            return null;
        }
        return preview(chunks::generate, chunkX, chunkZ);
    }

    /** A new outline of a chunk that is not generated, for the preview check, as a sky or island site gets it; null as {@link #previewNow} is. */
    @Nullable
    ChunkOutline outlineNow(World world, int chunkX, int chunkZ, ChunkSummary whole) {
        Chunks chunks = chunks(world);
        ChunkOutline shape = chunks == null ? null : preview(chunks::shape, chunkX, chunkZ);
        return shape == null ? whole.outline() : shape;
    }

    /** One way to make a preview; null when it cannot make this one. */
    private interface Maker<T> {
        @Nullable
        T make(int chunkX, int chunkZ);
    }

    @Nullable
    private <T> T preview(Maker<T> maker, int chunkX, int chunkZ) {
        long start = System.nanoTime();
        try {
            T made = maker.make(chunkX, chunkZ);
            if (made != null) {
                stats.previewed(System.nanoTime() - start);
            }
            return made;
        } catch (Exception | Error e) {
            if (e instanceof VirtualMachineError || e instanceof ThreadDeath) {
                throw (Error) e;
            }
            // Never stop the game: a generator that cannot make a scratch chunk only costs the candidates that need it.
            stats.previewFailed();
            log.previewFailure(chunkX, chunkZ, e);
            return null;
        }
    }

    /** The world-backed access, or null for a world that is not a server world. */
    @Nullable
    private static Chunks chunks(World world) {
        if (!(world instanceof WorldServer)) {
            return null;
        }
        WorldServer server = (WorldServer) world;
        ChunkProviderServer provider = server.getChunkProvider();
        return new Chunks() {
            @Override
            public boolean onServerThread() {
                return server.getMinecraftServer() != null && server.getMinecraftServer().isCallingFromMinecraftThread();
            }

            @Override
            public ChunkSummary loaded(int chunkX, int chunkZ) {
                // Read the map directly: getLoadedChunk would cancel a queued unload.
                Chunk chunk = provider.loadedChunks.get(ChunkPos.asLong(chunkX, chunkZ));
                return chunk == null ? null : BlockKinds.summarize(chunk, server.getSeaLevel() - 1);
            }

            @Override
            public boolean saved(int chunkX, int chunkZ) {
                return provider.isChunkGeneratedAt(chunkX, chunkZ);
            }

            @Override
            public ChunkSummary generate(int chunkX, int chunkZ) {
                return BlockKinds.summarize(provider.chunkGenerator.generateChunk(chunkX, chunkZ), server.getSeaLevel() - 1);
            }

            @Override
            public ChunkOutline shape(int chunkX, int chunkZ) {
                return LandShape.outline(server, provider.chunkGenerator, chunkX, chunkZ);
            }
        };
    }

    /** Drops the previews of a world that unloads. */
    synchronized void forget(Object owner) {
        cache.remove(owner);
        outlines.remove(owner);
    }

    /** A new server run starts with no previews. */
    synchronized void reset() {
        cache.clear();
        outlines.clear();
    }

    /** Previews cached for an owner; for tests only. */
    synchronized int cachedForTests(Object owner) {
        Map<Long, ChunkSummary> previews = cache.get(owner);
        return previews == null ? 0 : previews.size();
    }
}
