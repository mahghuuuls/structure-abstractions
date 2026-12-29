package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerHandler;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PendingHandoff;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Hands the markers of a placement built in parts to their handlers once it is complete. A marker
 * whose chunk is loaded at completion is handed off at once; any other is queued in the ledger and
 * handed off once at the end of the server tick in which its chunk loads. No chunk is loaded for
 * it. A queued marker whose container holds content by then is not handed off, with a WARN. The
 * ledger records each handoff before the handler runs, so a handler is never called twice, also
 * across restarts. The chests that get loot, see {@link ChestLoot}, wait in the same queue and
 * come after the markers of their chunk. Server thread only.
 */
public final class MarkerHandoff {

    private final PlacedTemplates templates;
    private final ChestLoot chests;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    /** Chunks with queued markers that loaded in this tick, per world. */
    private final Map<World, Set<Long>> due = new LinkedHashMap<>();

    public MarkerHandoff(PlacedTemplates templates, ChestLoot chests, GenerationStats stats, DiagnosticLog log) {
        this.templates = templates;
        this.chests = chests;
        this.stats = stats;
        this.log = log;
    }

    /**
     * Hands off or queues every marker of a placement that was just completed. Only markers with a
     * handler count, as for a placement built in one step.
     */
    void completed(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template) {
        boolean counted = !placement.test();
        Runnable loot = chests.completed(world, ledger, placement, type, template);
        for (Marker m : markersAt(template, placement)) {
            MarkerHandler handler = type.spec().markerHandlers().get(placement.markerName(m.name()).name);
            if (handler == null || placement.markersHandedOff().contains(m.name())) {
                continue;
            }
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            if (LoadedChunks.get(world, at.getX() >> 4, at.getZ() >> 4) != null) {
                if (ledger.claimMarker(placement, m.name())) {
                    handOff(world, placement, type, m, handler, counted);
                }
            } else if (placement.pendingHandoffs().stream().noneMatch(h -> h.marker().equals(m.name()))) {
                if (placement.assembly().isPlain()) {
                    ledger.queueHandoff(placement, m.name(), at.getX() >> 4, at.getZ() >> 4);
                } else {
                    // Its template could not be made again once one of its files has changed.
                    ledger.queueHandoff(placement, m);
                }
                stats.handoffQueued();
                log.markerQueued(placement.id(), type.id(), m.name(), at.getX() >> 4, at.getZ() >> 4);
            }
        }
        loot.run();
    }

    /** A chunk with queued markers loaded; they are handed off at the end of this tick. */
    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        World world = event.getWorld();
        if (world.isRemote) {
            return;
        }
        PlacementLedger ledger = Ledgers.of(world);
        Chunk chunk = event.getChunk();
        if (ledger != null && !ledger.queuedHandoffsIn(chunk.x, chunk.z).isEmpty()) {
            due.computeIfAbsent(world, w -> new LinkedHashSet<>()).add(Part.areaKey(chunk.x, chunk.z));
            for (Placement p : ledger.queuedHandoffsIn(chunk.x, chunk.z)) {
                chests.loaded(world, p, chunk);
            }
        }
    }

    /** Hands off the queued markers of the chunks that loaded in this tick and are still loaded. Called at the end of each server tick. */
    public void tick() {
        if (due.isEmpty()) {
            return;
        }
        Map<World, Set<Long>> now = new LinkedHashMap<>(due);
        due.clear();
        for (Map.Entry<World, Set<Long>> e : now.entrySet()) {
            World world = e.getKey();
            PlacementLedger ledger = Ledgers.of(world);
            if (ledger == null) {
                continue;
            }
            for (long key : e.getValue()) {
                int cx = (int) (key >> 32);
                int cz = (int) key;
                if (LoadedChunks.get(world, cx, cz) == null) {
                    // Unloaded again within the tick; the next load queues it again.
                    continue;
                }
                for (Placement p : ledger.queuedHandoffsIn(cx, cz)) {
                    handOffQueued(world, ledger, p, cx, cz);
                }
            }
        }
    }

    void handOffQueued(World world, PlacementLedger ledger, Placement p, int chunkX, int chunkZ) {
        if (p.state() != PlacementState.COMPLETED) {
            return;
        }
        List<PendingHandoff> here = new ArrayList<>();
        for (PendingHandoff h : p.pendingHandoffs()) {
            if (h.chunkX() == chunkX && h.chunkZ() == chunkZ) {
                here.add(h);
            }
        }
        StructureType type = templates.type(p);
        for (PendingHandoff h : here) {
            if (ChestLoot.isChest(h)) {
                continue;
            }
            Template template = h.placed() != null ? null : templates.template(p);
            Marker m = h.placed() != null ? h.placed() : template == null ? null : marker(template, p, h.marker());
            MarkerHandler handler = type == null || m == null ? null : type.spec().markerHandlers().get(p.markerName(h.marker()).name);
            if (handler == null) {
                // The type, template or handler went away: the marker stays queued until it is back.
                continue;
            }
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            Chunk chunk = LoadedChunks.get(world, at.getX() >> 4, at.getZ() >> 4);
            boolean content = chunk != null && PlacementBuilder.holdsContent(chunk.getTileEntity(at, Chunk.EnumCreateEntityType.CHECK));
            if (!ledger.claimQueuedMarker(p, h.marker())) {
                continue;
            }
            if (content) {
                log.markerNotHandedOff(p.id(), p.structureType(), h.marker(), "the container at " + at.getX() + " " + at.getY() + " " + at.getZ()
                        + " held content before its marker was handed off");
                continue;
            }
            handOff(world, p, type, m, handler, !p.test());
        }
        chests.waited(world, ledger, p, here);
    }

    private void handOff(World world, Placement p, StructureType type, Marker m, MarkerHandler handler, boolean counted) {
        if (counted) {
            stats.markerHandedOff();
        }
        BlockPos at = new BlockPos(m.x(), m.y(), m.z());
        try {
            call(handler, context(world, p, m));
            log.markerHandedOff(p.id(), type.id(), m.name(), at.getX(), at.getY(), at.getZ());
        } catch (RuntimeException | LinkageError e) {
            log.markerFailed(p.id(), type.id(), m.name(), e);
        }
    }

    /**
     * Calls the handler, then marks the marker's chunk as changed. A loot table set on a container
     * does not do that itself, so in a chunk that was built and saved earlier the game would not
     * save it. Also after a handler that throws, as it can have changed something before.
     */
    static void call(MarkerHandler handler, MarkerContext context) {
        try {
            handler.onMarker(context);
        } finally {
            Chunk chunk = LoadedChunks.get(context.world(), context.pos().getX() >> 4, context.pos().getZ() >> 4);
            if (chunk != null) {
                chunk.markDirty();
            }
        }
    }

    /** What a handler is told about a marker, given in world positions. */
    static MarkerContext context(World world, Placement p, Marker m) {
        Assembly.MarkerName name = p.markerName(m.name());
        return new MarkerContext(world, new BlockPos(m.x(), m.y(), m.z()), EnumFacing.byHorizontalIndex(m.facingIndex()), name.name, p.structureType(), p.id(),
                name.piece, name.copy);
    }

    /** The template's markers turned and moved to the placement's anchor, in world positions. */
    static List<Marker> markersAt(Template template, Placement p) {
        return template.view(p.libraryRotation()).markersAt(p.anchorX(), p.anchorY(), p.anchorZ());
    }

    /** The first marker of that name, in world positions, as a placement built in one step hands it off. */
    @Nullable
    private static Marker marker(Template template, Placement p, String name) {
        for (Marker m : markersAt(template, p)) {
            if (m.name().equals(name)) {
                return m;
            }
        }
        return null;
    }

    /** Forgets a world that unloads; its queued markers stay in the ledger. */
    public void forget(World world) {
        due.remove(world);
        chests.forget(world);
    }

    public void reset() {
        due.clear();
        chests.reset();
    }
}
