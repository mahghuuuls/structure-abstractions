package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.world.World;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Developer check of the terrain preview: an operator previews chunks that are not generated yet;
 * when the game really generates one, before any population writes into it, its blocks are
 * compared with the preview. The game generates a chunk and loads it before its own population and
 * before any neighbour's population can reach it, so the comparison sees the generator's output
 * only. At most {@value #MAX_PENDING} previews wait at a time.
 */
public final class PreviewCheck {

    static final int MAX_PENDING = 2048;
    private static final int MAX_LISTED = 10;

    private final TerrainPreview preview;
    private final Map<String, ChunkSummary> pending = new LinkedHashMap<>();
    /** What a sky or island site would read of the waiting chunks. */
    private final Map<String, ChunkOutline> outlines = new HashMap<>();
    private volatile boolean anyPending;
    private final List<String> mismatches = new ArrayList<>();
    private int compared;
    private int exact;
    private long columns;
    private long blocks;
    private long waterDepths;

    public PreviewCheck(TerrainPreview preview) {
        this.preview = preview;
    }

    static String key(int dimension, int chunkX, int chunkZ) {
        return dimension + ":" + chunkX + ":" + chunkZ;
    }

    /**
     * Previews every chunk of the square that is not generated, up to the pending limit; returns
     * how many were previewed, which is 0 off the server thread, where previews do not run.
     */
    public int previewSquare(World world, int centerX, int centerZ, int radius) {
        int n = 0;
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                synchronized (this) {
                    if (pending.size() >= MAX_PENDING) {
                        return n;
                    }
                }
                ChunkSummary s = preview.previewNow(world, x, z);
                if (s != null) {
                    expect(key(world.provider.getDimension(), x, z), s, preview.outlineNow(world, x, z, s));
                    n++;
                }
            }
        }
        return n;
    }

    synchronized void expect(String key, ChunkSummary previewed, ChunkOutline outline) {
        pending.put(key, previewed);
        outlines.put(key, outline);
        anyPending = true;
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!anyPending || event.getWorld().isRemote) {
            return;
        }
        String key = key(event.getWorld().provider.getDimension(), event.getChunk().x, event.getChunk().z);
        ChunkSummary expected;
        synchronized (this) {
            expected = pending.get(key);
        }
        if (expected != null) {
            generated(key, BlockKinds.summarize(event.getChunk(), event.getWorld().getSeaLevel() - 1));
        }
    }

    /** A previewed chunk was really generated: compares it with its preview. */
    synchronized void generated(String key, ChunkSummary real) {
        ChunkSummary expected = pending.remove(key);
        anyPending = !pending.isEmpty();
        if (expected == null) {
            return;
        }
        waterDepths += outlines.remove(key).waterDepthsUnlike(real.outline());
        ChunkSummary.Difference d = expected.differenceFrom(real);
        compared++;
        if (d.none()) {
            exact++;
            return;
        }
        columns += d.columns;
        blocks += d.blocks;
        if (mismatches.size() < MAX_LISTED) {
            mismatches.add("chunk " + key + ": " + d.columns + " column(s), " + d.blocks + " block(s) differ; first at " + d.firstBlock);
        }
    }

    public synchronized List<String> report() {
        List<String> lines = new ArrayList<>();
        lines.add("preview check: " + compared + " chunk(s) compared, " + exact + " exact, " + columns + " ground column(s) and " + blocks
                + " block(s) differ in the others; " + waterDepths + " column(s) with another water depth; " + pending.size() + " previewed chunk(s) not generated yet");
        lines.addAll(mismatches);
        return lines;
    }

    /** Drops the waiting previews of a dimension whose world unloads. */
    public synchronized void worldUnloaded(@Nullable World world) {
        if (world != null) {
            String prefix = world.provider.getDimension() + ":";
            pending.keySet().removeIf(k -> k.startsWith(prefix));
            outlines.keySet().retainAll(pending.keySet());
            anyPending = !pending.isEmpty();
        }
    }

    public synchronized void reset() {
        pending.clear();
        outlines.clear();
        anyPending = false;
        waterDepths = 0;
        mismatches.clear();
        compared = 0;
        exact = 0;
        columns = 0;
        blocks = 0;
    }

    synchronized int pendingForTests() {
        return pending.size();
    }
}
