package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerHandler;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.block.BlockFalling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityLockableLoot;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Builds a reserved placement and finishes it. Building clears the declared clear spaces, fills
 * the foundation, then writes the non-air template blocks, rotated, with their tile entity data.
 * Captured air is never written, so the world's own blocks stay wherever the template has air
 * outside a clear space. Nothing is written inside a preserve space: a {@link Template} cannot
 * hold blocks or clear spaces there, and the planner leaves preserve spaces out of the
 * foundation. Every write lies inside the columns of the template's extent, which the planner
 * placed inside the population area or, for a test placement, inside chunks it found loaded and
 * decorated.
 *
 * <p>Finishing checks that every entrance route holds only air or the template's own blocks and
 * that no container at a marker already holds content; a placement that fails either check is
 * suspended and its markers never run. Otherwise the ledger marks it completed, and only then is
 * each marker handed to its handler, once; the ledger records each handoff.
 *
 * <p>All of this happens in the call that reserved the placement. With the developer pause points
 * on, the build stops before its first block, halfway through its blocks, and before the checks;
 * an operator queues a paused build with {@link #requestResume}, and the following server tick
 * ends run queued builds to their next stop, a few per tick, once their chunks are loaded. A
 * paused build lives in memory only; when its world unloads or the server restarts, its
 * placement stays unfinished in the ledger.
 */
public final class PlacementBuilder {

    /**
     * Block update flags: send to clients (2) and skip observer updates (16), without neighbour
     * notifications. Blocks that notify their own neighbours when added, such as chests, still
     * do; those neighbours lie within chunks the planner found loaded.
     */
    private static final int FLAGS = 2 | 16;

    /** Most paused builds run on at one server tick end. */
    private static final int RESUMES_PER_TICK = 4;

    /** The named stops of a build, in order. */
    enum Step {
        BEFORE_FIRST_BLOCK("before the first block"),
        HALFWAY("halfway"),
        BEFORE_CHECKS("before the checks"),
        FINISHED("finished");

        final String label;

        Step(String label) {
            this.label = label;
        }
    }

    /** One build in progress, with what it needs to go on after a pause. */
    private static final class Job {
        final World world;
        final PlacementLedger ledger;
        final Placement placement;
        final StructureType type;
        final Template template;
        final Foundation foundation;
        Step next = Step.BEFORE_FIRST_BLOCK;
        /** The step this build last stopped at; reaching it again means go on. */
        @Nullable
        Step pausedAt;
        long nanos;

        Job(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template, Foundation foundation) {
            this.world = world;
            this.ledger = ledger;
            this.placement = placement;
            this.type = type;
            this.template = template;
            this.foundation = foundation;
        }
    }

    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final BooleanSupplier pausePoints;
    private final Map<Long, Job> paused = new LinkedHashMap<>();
    private final List<Long> resumeRequests = new ArrayList<>();

    /**
     * @param pausePoints whether the developer pause points are on; read at each step
     */
    public PlacementBuilder(GenerationStats stats, DiagnosticLog log, BooleanSupplier pausePoints) {
        this.stats = stats;
        this.log = log;
        this.pausePoints = pausePoints;
    }

    /**
     * Builds and finishes the placement, or with pause points on, builds it up to its first stop.
     * Statistics count world generation only, so a test placement is not counted.
     *
     * @param foundation the foundation the planner worked out for this placement; its boxes are
     *                   part of the placement's terrain-change space
     * @return the step the build stopped at: {@link Step#FINISHED} unless pause points are on
     */
    Step build(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template, Foundation foundation) {
        return run(new Job(world, ledger, placement, type, template, foundation));
    }

    /**
     * Queues paused builds to go on at the next server tick end: one placement id, or all of them
     * when {@code id} is null.
     *
     * @return the ids queued; empty when nothing with that id is paused
     */
    public List<Long> requestResume(@Nullable Long id) {
        List<Long> queued = new ArrayList<>();
        for (Long paused : this.paused.keySet()) {
            if ((id == null || id.equals(paused)) && !resumeRequests.contains(paused)) {
                resumeRequests.add(paused);
                queued.add(paused);
            }
        }
        return queued;
    }

    /**
     * Runs queued paused builds to their next stop, at most a few per call; a build whose chunks are
     * not all loaded waits for a later tick. Called at the end of each server tick.
     */
    public void resumeRequested() {
        int ran = 0;
        java.util.Iterator<Long> queued = resumeRequests.iterator();
        while (queued.hasNext() && ran < RESUMES_PER_TICK) {
            Job job = paused.get(queued.next());
            if (job == null) {
                queued.remove();
                continue;
            }
            // The extent holds everything the build writes or reads: its spaces, routes and markers.
            Placement p = job.placement;
            Box all = job.template.view(p.libraryRotation()).extent().offset(p.anchorX(), p.anchorY(), p.anchorZ());
            if (!job.world.isAreaLoaded(new BlockPos(all.minX(), all.minY(), all.minZ()), new BlockPos(all.maxX(), all.maxY(), all.maxZ()))) {
                continue;
            }
            queued.remove();
            paused.remove(job.placement.id());
            run(job);
            ran++;
        }
    }

    /** Forgets the paused builds of a world that unloads; their placements stay unfinished. */
    public void forget(World world) {
        paused.values().removeIf(job -> job.world == world);
        resumeRequests.removeIf(id -> !paused.containsKey(id));
    }

    /** Forgets paused builds at the end of a server run; their placements stay unfinished. */
    public void reset() {
        paused.clear();
        resumeRequests.clear();
    }

    private Step run(Job job) {
        long start = System.nanoTime();
        try {
            while (job.next != Step.FINISHED) {
                if (pausePoints.getAsBoolean() && job.pausedAt != job.next) {
                    job.pausedAt = job.next;
                    paused.put(job.placement.id(), job);
                    log.buildPaused(job.placement.id(), job.type.id(), job.next.label);
                    return job.next;
                }
                switch (job.next) {
                    case BEFORE_FIRST_BLOCK:
                        job.ledger.setState(job.placement, PlacementState.UNDER_CONSTRUCTION, "");
                        clearAndFound(job);
                        writeBlocks(job, 0, job.template.blocks().size() / 2);
                        job.next = Step.HALFWAY;
                        break;
                    case HALFWAY:
                        writeBlocks(job, job.template.blocks().size() / 2, job.template.blocks().size());
                        job.next = Step.BEFORE_CHECKS;
                        break;
                    default:
                        finish(job);
                        job.next = Step.FINISHED;
                        break;
                }
            }
            return Step.FINISHED;
        } finally {
            job.nanos += System.nanoTime() - start;
            if (job.next == Step.FINISHED && !job.placement.test()) {
                stats.buildTime(job.nanos);
            }
        }
    }

    private static void clearAndFound(Job job) {
        Placement p = job.placement;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        VolumeSet clearSpaces = job.template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        for (Box box : clearSpaces.boxes()) {
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    for (int z = box.minZ(); z <= box.maxZ(); z++) {
                        pos.setPos(x, y, z);
                        if (!job.world.isAirBlock(pos)) {
                            job.world.setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
                        }
                    }
                }
            }
        }
        Rotation rotation = Rotations.toMinecraft(p.libraryRotation());
        for (Foundation.Fill fill : job.foundation.fills()) {
            IBlockState state = foundationBlock(fill.bottom, rotation);
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                pos.setPos(fill.box.minX(), y, fill.box.minZ());
                job.world.setBlockState(pos, state, FLAGS);
            }
        }
    }

    /** Writes the template's non-air blocks with indexes from {@code from} up to, not including, {@code to}. */
    private static void writeBlocks(Job job, int from, int to) {
        Placement p = job.placement;
        TemplateTransform transform = job.template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        Rotation rotation = Rotations.toMinecraft(transform.rotation());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<TemplateBlock> blocks = job.template.blocks();
        for (int i = from; i < to; i++) {
            TemplateBlock block = blocks.get(i);
            if (block.air()) {
                continue;
            }
            pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
            job.world.setBlockState(pos, block.state().withRotation(rotation), FLAGS);
            NBTTagCompound data = block.tileData();
            if (data != null) {
                TileEntity tile = job.world.getTileEntity(pos);
                if (tile != null) {
                    data.setInteger("x", pos.getX());
                    data.setInteger("y", pos.getY());
                    data.setInteger("z", pos.getZ());
                    tile.readFromNBT(data);
                    tile.rotate(rotation);
                    tile.markDirty();
                }
            }
        }
    }

    /** The access recheck and the content check, then completion and the marker handoff. */
    private void finish(Job job) {
        Placement p = job.placement;
        BlockPos obstruction = obstruction(job);
        if (obstruction != null) {
            suspend(job, "access obstructed", "a block that the template does not place lies in an entrance route at "
                    + obstruction.getX() + " " + obstruction.getY() + " " + obstruction.getZ());
            return;
        }
        List<Marker> markers = markersAt(job);
        for (Marker m : markers) {
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            if (holdsContent(job.world.getTileEntity(at))) {
                suspend(job, "content before completion", "the container at marker " + m.name() + " at " + at.getX() + " " + at.getY() + " "
                        + at.getZ() + " held content before the placement was complete");
                return;
            }
        }
        job.ledger.setState(p, PlacementState.COMPLETED, "");
        if (!p.test()) {
            stats.completed(p.dimension(), p.id());
        }
        for (Marker m : markers) {
            MarkerHandler handler = job.type.spec().markerHandlers().get(m.name());
            if (handler == null || p.markersHandedOff().contains(m.name())) {
                continue;
            }
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            try {
                handler.onMarker(new MarkerContext(job.world, at, EnumFacing.byHorizontalIndex(m.facingIndex()), m.name(), job.type.id(), p.id()));
                log.markerHandedOff(p.id(), job.type.id(), m.name(), at.getX(), at.getY(), at.getZ());
            } catch (RuntimeException | LinkageError e) {
                log.markerFailed(p.id(), job.type.id(), m.name(), e);
            } finally {
                // Recorded whether or not the handler finished, so it is never called twice.
                job.ledger.markerHandedOff(p, m.name());
                if (!p.test()) {
                    stats.markerHandedOff();
                }
            }
        }
    }

    /** The template's markers turned and moved to the placement's anchor. */
    private static List<Marker> markersAt(Job job) {
        Placement p = job.placement;
        List<Marker> out = new ArrayList<>();
        for (Marker m : job.template.view(p.libraryRotation()).markers()) {
            out.add(new Marker(m.name(), p.anchorX() + m.x(), p.anchorY() + m.y(), p.anchorZ() + m.z(), m.facingIndex()));
        }
        return out;
    }

    /**
     * The first entrance-route cell that holds something other than air or the block the template
     * itself puts there, or null when every route is free.
     */
    @Nullable
    private static BlockPos obstruction(Job job) {
        Placement p = job.placement;
        if (p.accessRoutes().isEmpty()) {
            return null;
        }
        TemplateTransform transform = job.template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        Map<BlockPos, IBlockState> own = new HashMap<>();
        for (TemplateBlock block : job.template.blocks()) {
            int x = transform.worldX(block.x(), block.z());
            int y = transform.worldY(block.y());
            int z = transform.worldZ(block.x(), block.z());
            if (!block.air() && routes.contains(x, y, z)) {
                own.put(new BlockPos(x, y, z), block.state());
            }
        }
        for (Box route : p.accessRoutes()) {
            for (BlockPos at : BlockPos.getAllInBoxMutable(new BlockPos(route.minX(), route.minY(), route.minZ()),
                    new BlockPos(route.maxX(), route.maxY(), route.maxZ()))) {
                if (job.world.isAirBlock(at)) {
                    continue;
                }
                IBlockState expected = own.get(at.toImmutable());
                if (expected == null || expected.getBlock() != job.world.getBlockState(at).getBlock()) {
                    return at.toImmutable();
                }
            }
        }
        return null;
    }

    /**
     * Whether a tile entity holds content: a loot table not yet rolled, or any item. A chest's
     * loot table is checked first, and its slots only when it has none, so reading a slot never
     * rolls the loot.
     */
    private static boolean holdsContent(@Nullable TileEntity tile) {
        if (tile instanceof TileEntityLockableLoot && ((TileEntityLockableLoot) tile).getLootTable() != null) {
            return true;
        }
        if (tile instanceof IInventory) {
            IInventory inventory = (IInventory) tile;
            for (int i = 0; i < inventory.getSizeInventory(); i++) {
                if (!inventory.getStackInSlot(i).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void suspend(Job job, String reason, String detail) {
        Placement p = job.placement;
        job.ledger.setState(p, PlacementState.SUSPENDED, reason);
        if (!p.test()) {
            stats.suspended(p.dimension(), p.id());
        }
        log.placementSuspended(p.id(), job.type.id(), p.anchorX(), p.anchorY(), p.anchorZ(), reason, detail);
    }

    /**
     * The block a foundation column is filled with: the column's lowest template block, turned,
     * when it is a full opaque cube without block data and does not fall, so the foundation
     * continues the wall or floor the author built above it; otherwise cobblestone, so stairs,
     * slabs, chests, sand and the like are never repeated downward. The author chooses the
     * lowest blocks, so whatever full block they put there is repeated.
     */
    @SuppressWarnings("deprecation")
    static IBlockState foundationBlock(TemplateBlock bottom, Rotation rotation) {
        IBlockState state = bottom.state();
        if (bottom.tileData() == null && state.isFullCube() && state.isOpaqueCube() && !state.getBlock().hasTileEntity(state)
                && !(state.getBlock() instanceof BlockFalling)) {
            return state.withRotation(rotation);
        }
        return Blocks.COBBLESTONE.getDefaultState();
    }
}
