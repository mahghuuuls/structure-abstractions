package com.mahghuuuls.structureabstractions.clash;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;

/**
 * Watches completed placements for changes by later world generation (coverage layer 4): when a
 * placement is looked at, and when its watch ends. What is compared is up to
 * {@link ColumnFingerprints}.
 * <p>
 * It takes the fingerprints in the call that completes the placement. It checks again from a late world generator for each chunk that can still write
 * into a watched placement, so a writer in the same pass is caught, and at server tick end. A check
 * reads loaded chunks only. The first counted change is reported once and ends the watch.
 * <p>
 * A watch ends without a further check as soon as a player is in or next to a chunk the placement
 * touches, looked at for every watch at every tick, so a player's own edits are never reported. It
 * ends after a last check once every chunk that can write into it is populated, looked at for a few
 * watches per tick. Server thread only.
 */
public final class ClashMonitor implements IWorldGenerator {

    /** The blocks a placement's build placed, or null when its template is not the one it was built with. */
    public interface Built {
        @Nullable
        ChunkBlocks.Source of(Placement placement);
    }

    /** How many watched placements one tick checks for populated writer chunks, per world. */
    static final int PER_TICK = 8;

    private final BooleanSupplier enabled;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final Function<World, PlacementLedger> ledgers;
    private final Built built;
    private final Map<World, Watches> watches = new WeakHashMap<>();

    /** The watched placements of one world: in tick order, by each chunk that can write into them, and by each contact chunk. */
    private static final class Watches {
        final LinkedHashSet<Long> order = new LinkedHashSet<>();
        final Map<Long, Set<Long>> byWriterChunk = new HashMap<>();
        final Map<Long, Set<Long>> byContactChunk = new HashMap<>();
    }

    public ClashMonitor(BooleanSupplier enabled, GenerationStats stats, DiagnosticLog log, Function<World, PlacementLedger> ledgers, Built built) {
        this.enabled = enabled;
        this.stats = stats;
        this.log = log;
        this.ledgers = ledgers;
        this.built = built;
    }

    /** Starts watching a placement that just completed: its fingerprint is taken from the world now. */
    public void completed(World world, PlacementLedger ledger, Placement placement) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        ChunkBlocks.Source blocks = built.of(placement);
        if (blocks == null) {
            return;
        }
        ClashRecord record = ColumnFingerprints.take(blocks, reader(world));
        if (record == null) {
            return;
        }
        ledger.setClash(placement, record);
        watch(world, placement.id(), record);
    }

    /** Picks up the watches a world's records hold, at world load. */
    public void worldLoaded(World world, PlacementLedger ledger) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        for (Placement p : ledger.all()) {
            if (p.clash() != null && p.clash().state() == ClashRecord.State.WATCHING) {
                watch(world, p.id(), p.clash());
            }
        }
    }

    public void forget(World world) {
        watches.remove(world);
    }

    public void reset() {
        watches.clear();
    }

    private void watch(World world, long id, ClashRecord record) {
        Watches w = watches.computeIfAbsent(world, k -> new Watches());
        w.order.add(id);
        Box columns = columnBounds(record);
        index(w.byWriterChunk, ClashRules.writerChunks(columns), id, true);
        index(w.byContactChunk, ClashRules.contactChunks(columns), id, true);
    }

    /** Stops watching; the record still holds its columns, so only its own index entries are visited. */
    private void unwatch(World world, long id, ClashRecord record) {
        Watches w = watches.get(world);
        if (w == null) {
            return;
        }
        w.order.remove(id);
        if (record.columnCount() > 0) {
            Box columns = columnBounds(record);
            index(w.byWriterChunk, ClashRules.writerChunks(columns), id, false);
            index(w.byContactChunk, ClashRules.contactChunks(columns), id, false);
        }
    }

    private static void index(Map<Long, Set<Long>> map, int[] chunks, long id, boolean add) {
        for (int cx = chunks[0]; cx <= chunks[1]; cx++) {
            for (int cz = chunks[2]; cz <= chunks[3]; cz++) {
                long key = chunkKey(cx, cz);
                if (add) {
                    map.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(id);
                } else {
                    Set<Long> ids = map.get(key);
                    if (ids != null && ids.remove(id) && ids.isEmpty()) {
                        map.remove(key);
                    }
                }
            }
        }
    }

    /** The late world generator: checks the watched placements this chunk's population can write into. */
    @Override
    public void generate(Random random, int chunkX, int chunkZ, World world, IChunkGenerator chunkGenerator, IChunkProvider chunkProvider) {
        if (world.isRemote || !enabled.getAsBoolean()) {
            return;
        }
        Watches w = watches.get(world);
        if (w == null) {
            return;
        }
        Set<Long> ids = w.byWriterChunk.get(chunkKey(chunkX, chunkZ));
        PlacementLedger ledger = ids == null ? null : ledgers.apply(world);
        if (ledger == null) {
            return;
        }
        for (Long id : new ArrayList<>(ids)) {
            Placement p = ledger.get(id);
            if (p != null) {
                check(world, ledger, p);
            }
        }
    }

    /**
     * Server tick end: every watch a player is in or next to ends at once, without a check; then a
     * few watches per world are looked at for populated writer chunks.
     */
    public void tick(Iterable<? extends World> worlds) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        for (World world : worlds) {
            Watches w = watches.get(world);
            if (w == null || w.order.isEmpty()) {
                continue;
            }
            PlacementLedger ledger = ledgers.apply(world);
            if (ledger == null) {
                continue;
            }
            Set<Long> contact = new HashSet<>();
            for (EntityPlayer player : world.playerEntities) {
                Set<Long> ids = w.byContactChunk.get(chunkKey(player.chunkCoordX, player.chunkCoordZ));
                if (ids != null) {
                    contact.addAll(ids);
                }
            }
            for (Long id : contact) {
                Placement p = ledger.get(id);
                if (p != null && p.clash() != null && p.clash().state() == ClashRecord.State.WATCHING) {
                    endClean(world, ledger, p, "a player is in or next to a chunk it touches");
                }
            }
            List<Long> turn = new ArrayList<>();
            for (Long id : w.order) {
                turn.add(id);
                if (turn.size() == PER_TICK) {
                    break;
                }
            }
            for (Long id : turn) {
                Placement p = ledger.get(id);
                if (p == null || p.clash() == null || p.clash().state() != ClashRecord.State.WATCHING) {
                    if (p != null && p.clash() != null) {
                        unwatch(world, id, p.clash());
                    } else {
                        w.order.remove(id);
                    }
                    continue;
                }
                // Looked at again after every other watched placement.
                w.order.remove(id);
                w.order.add(id);
                if (writersPopulated(world, columnBounds(p.clash())) && check(world, ledger, p) != Outcome.NOT_LOADED
                        && p.clash().state() == ClashRecord.State.WATCHING) {
                    endClean(world, ledger, p, "every chunk that can write into it is populated");
                }
            }
        }
    }

    private void endClean(World world, PlacementLedger ledger, Placement p, String why) {
        ClashRecord r = p.clash();
        unwatch(world, p.id(), r);
        ledger.setClash(p, r.clean());
        log.clashWatchEnded(p.id(), p.structureType(), why);
    }

    private enum Outcome {
        NOT_LOADED, UNCHANGED, NATURAL_ONLY, REPORTED
    }

    /** Compares the world with the fingerprint; reports and ends the watch at the first counted change. */
    private Outcome check(World world, PlacementLedger ledger, Placement p) {
        ClashRecord r = p.clash();
        if (r == null || r.state() != ClashRecord.State.WATCHING) {
            return Outcome.UNCHANGED;
        }
        for (int i = 0; i < r.columnCount(); i++) {
            if (LoadedChunks.get(world, r.columnX(i) >> 4, r.columnZ(i) >> 4) == null) {
                return Outcome.NOT_LOADED;
            }
        }
        ChunkBlocks.Source blocks = built.of(p);
        if (blocks == null) {
            // The template changed or went away: nothing to compare with any more.
            return Outcome.UNCHANGED;
        }
        ColumnFingerprints.Changes changes = ColumnFingerprints.compare(r, blocks, reader(world));
        int counted = changes.clashes;
        int naturalOnly = changes.natural;
        if (counted > 0) {
            int firstX = r.columnX(changes.firstClash);
            int firstZ = r.columnZ(changes.firstClash);
            unwatch(world, p.id(), r);
            ledger.setClash(p, r.changed(counted, firstX, firstZ));
            if (!p.test()) {
                stats.clashReported();
            }
            log.clashReported(p.id(), p.structureType(), p.anchorX(), p.anchorY(), p.anchorZ(), counted, r.totalColumns(), firstX, firstZ);
            return Outcome.REPORTED;
        }
        if (naturalOnly > 0) {
            log.clashNaturalOnly(p.id(), p.structureType(), naturalOnly);
            return Outcome.NATURAL_ONLY;
        }
        return Outcome.UNCHANGED;
    }

    /** The world's loaded chunks; none is ever loaded to be read. */
    private static ColumnFingerprints.Chunks reader(World world) {
        return (cx, cz) -> {
            Chunk chunk = LoadedChunks.get(world, cx, cz);
            return chunk == null ? null : chunk::getBlockState;
        };
    }

    /** Whether every chunk that can write into the columns is loaded and populated. A chunk not loaded is not known. */
    private static boolean writersPopulated(World world, Box columns) {
        int[] c = ClashRules.writerChunks(columns);
        for (int cx = c[0]; cx <= c[1]; cx++) {
            for (int cz = c[2]; cz <= c[3]; cz++) {
                Chunk chunk = LoadedChunks.get(world, cx, cz);
                if (chunk == null || !chunk.isTerrainPopulated()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Box columnBounds(ClashRecord r) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < r.columnCount(); i++) {
            minX = Math.min(minX, r.columnX(i));
            maxX = Math.max(maxX, r.columnX(i));
            minZ = Math.min(minZ, r.columnZ(i));
            maxZ = Math.max(maxZ, r.columnZ(i));
        }
        return Box.between(minX, 0, minZ, maxX, 0, maxZ);
    }

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }
}
