package com.mahghuuuls.structureabstractions.clash;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBush;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockReed;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fluids.IFluidBlock;
import net.minecraftforge.fml.common.IWorldGenerator;

/**
 * Watches completed placements for changes by later world generation (coverage layer 4) and is
 * the one owner of the column fingerprints, the natural-change filter and the end rules.
 * <p>
 * At completion it hashes, per column, the cells the build placed, as the world holds them; a cell
 * that already holds another block than the build placed (a marker handler may replace its block)
 * is left out. It checks again from a late world generator for each chunk that can still write
 * into a watched placement, so a writer in the same pass is caught, and at server tick end. A check
 * reads loaded chunks only. Changed columns are read cell by cell against the blocks the build
 * placed; only a change of block counts, and not when the filter calls it natural. The first
 * counted change is reported once and ends the watch.
 * <p>
 * A watch ends without a further check as soon as a player is in or next to a chunk the placement
 * touches, looked at for every watch at every tick, so a player's own edits are never reported. It
 * ends after a last check once every chunk that can write into it is populated, looked at for a few
 * watches per tick. Server thread only.
 */
public final class ClashMonitor implements IWorldGenerator {

    /** The blocks a placement's build placed, by position, or null when its template is not the one it was built with. */
    public interface Built {
        @Nullable
        Map<BlockPos, IBlockState> of(Placement placement);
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
        Map<BlockPos, IBlockState> placed = built.of(placement);
        if (placed == null || placed.isEmpty()) {
            return;
        }
        List<Integer> excluded = new ArrayList<>();
        Map<BlockPos, IBlockState> kept = new HashMap<>();
        for (Map.Entry<BlockPos, IBlockState> e : placed.entrySet()) {
            // A cell in a chunk that is not loaded (a far part of a large placement) is not read, and so not watched.
            IBlockState now = LoadedChunks.state(world, e.getKey());
            if (now != null && now.getBlock() == e.getValue().getBlock()) {
                kept.put(e.getKey(), e.getValue());
            } else {
                excluded.add(e.getKey().getX());
                excluded.add(e.getKey().getY());
                excluded.add(e.getKey().getZ());
            }
        }
        TreeMap<Long, List<BlockPos>> columns = columns(kept.keySet());
        if (columns.isEmpty()) {
            return;
        }
        int[] xz = new int[columns.size() * 2];
        int[] hashes = new int[columns.size()];
        int i = 0;
        for (List<BlockPos> cells : columns.values()) {
            xz[2 * i] = cells.get(0).getX();
            xz[2 * i + 1] = cells.get(0).getZ();
            hashes[i] = hash(world, cells);
            i++;
        }
        int[] out = new int[excluded.size()];
        for (int k = 0; k < out.length; k++) {
            out[k] = excluded.get(k);
        }
        ClashRecord record = ClashRecord.watching(xz, hashes, out);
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
        Map<BlockPos, IBlockState> placed = null;
        TreeMap<Long, List<BlockPos>> columns = null;
        int naturalOnly = 0;
        int counted = 0;
        int firstX = 0;
        int firstZ = 0;
        for (int i = 0; i < r.columnCount(); i++) {
            if (placed == null) {
                placed = built.of(p);
                if (placed == null) {
                    // The template changed or went away: nothing to compare with any more.
                    return Outcome.UNCHANGED;
                }
                Set<BlockPos> watched = new HashSet<>(placed.keySet());
                for (int e = 0; e < r.excludedCount(); e++) {
                    watched.remove(new BlockPos(r.excluded(e, 0), r.excluded(e, 1), r.excluded(e, 2)));
                }
                columns = columns(watched);
            }
            List<BlockPos> cells = columns.get(columnKey(r.columnX(i), r.columnZ(i)));
            if (cells == null || hash(world, cells) == r.hash(i)) {
                continue;
            }
            boolean clash = false;
            for (BlockPos at : cells) {
                IBlockState was = placed.get(at);
                IBlockState now = LoadedChunks.state(world, at);
                if (was.getBlock() != now.getBlock() && !ClashRules.natural(kind(was), kind(now))) {
                    clash = true;
                    break;
                }
            }
            if (clash) {
                if (counted == 0) {
                    firstX = r.columnX(i);
                    firstZ = r.columnZ(i);
                }
                counted++;
            } else {
                naturalOnly++;
            }
        }
        if (counted > 0) {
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

    /** The cells grouped by column, each column's cells from the bottom up, columns in a fixed order. */
    private static TreeMap<Long, List<BlockPos>> columns(Set<BlockPos> cells) {
        TreeMap<Long, List<BlockPos>> columns = new TreeMap<>();
        for (BlockPos at : cells) {
            columns.computeIfAbsent(columnKey(at.getX(), at.getZ()), k -> new ArrayList<>()).add(at);
        }
        for (List<BlockPos> column : columns.values()) {
            column.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        }
        return columns;
    }

    private static int hash(World world, List<BlockPos> cells) {
        int h = ClashRules.EMPTY;
        for (BlockPos at : cells) {
            IBlockState now = LoadedChunks.state(world, at);
            // Completion keeps loaded cells only; a cell that is not loaded is never read, so no chunk is loaded.
            h = ClashRules.mix(h, at.getY(), now == null ? 0 : Block.getStateId(now));
        }
        return h;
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

    /** What a block is for the natural-change filter. */
    @SuppressWarnings("deprecation")
    static ClashRules.Kind kind(IBlockState state) {
        Block block = state.getBlock();
        Material material = state.getMaterial();
        if (material == Material.AIR) {
            return ClashRules.Kind.AIR;
        }
        if (material.isLiquid() || block instanceof IFluidBlock) {
            return ClashRules.Kind.FLUID;
        }
        if (block instanceof BlockFalling) {
            return ClashRules.Kind.FALLING;
        }
        if (block instanceof BlockLeaves || material == Material.LEAVES) {
            return ClashRules.Kind.LEAVES;
        }
        if (block == Blocks.SNOW_LAYER) {
            return ClashRules.Kind.SNOW_LAYER;
        }
        if (block instanceof BlockBush || block instanceof BlockVine || block instanceof BlockReed || block instanceof BlockCactus) {
            return ClashRules.Kind.PLANT;
        }
        if (block == Blocks.GRASS || block == Blocks.DIRT || block == Blocks.MYCELIUM || block == Blocks.FARMLAND || block == Blocks.GRASS_PATH) {
            return ClashRules.Kind.SOIL;
        }
        return ClashRules.Kind.OTHER;
    }

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    private static long columnKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }
}
