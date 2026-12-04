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
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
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
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * Builds a reserved placement and finishes it. Building clears the declared clear spaces, takes
 * away what they cut loose from trees ({@link CutTrees}), fills the foundation, then writes the
 * non-air template blocks, rotated, with their tile entity data.
 * Captured air is never written, so the world's own blocks stay wherever the template has air
 * outside a clear space, except the tree parts, snow, vines and cocoa that the clear spaces cut
 * loose. Nothing is written inside a preserve space: a {@link Template} cannot hold blocks or clear
 * spaces there, the planner leaves preserve spaces out of the foundation, and the cut-tree step
 * leaves them as they are. The template's blocks, clear spaces and foundation lie inside the
 * columns of its extent, which the planner placed inside the population area or, for a test
 * placement, inside chunks it found loaded and decorated. The cut-tree step reads and writes inside
 * the columns it is given: the population area during world generation, otherwise the footprint.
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
 * paused build lives in memory; the step it stopped at and a fingerprint of the cells it will
 * still write over are saved with its record. Before a build goes on, after a pause, a restart
 * ({@link #recover}) or an operator's retry, it checks that the world still holds what it
 * expects, and is suspended with reason "world changed" when it does not.
 */
public final class PlacementBuilder {

    /**
     * Block update flags: send to clients (2) and skip observer updates (16), without neighbour
     * notifications. Blocks that notify their own neighbours when added, such as chests, still
     * do; those neighbours lie within chunks the planner found loaded.
     */
    private static final int FLAGS = 2 | 16;

    /** The fingerprint of no cells. */
    private static final long EMPTY_FINGERPRINT = 0xcbf29ce484222325L;

    /** Most paused builds run on at one server tick end. */
    private static final int RESUMES_PER_TICK = 4;

    /** The named stops of a build, in order. */
    public enum Step {
        BEFORE_FIRST_BLOCK("before the first block"),
        HALFWAY("halfway"),
        BEFORE_CHECKS("before the checks"),
        FINISHED("finished");

        public final String label;

        Step(String label) {
            this.label = label;
        }
    }

    /** One build in progress, with what it needs to go on after a pause or a restart. */
    private static final class Job {
        final World world;
        final PlacementLedger ledger;
        final Placement placement;
        final StructureType type;
        final Template template;
        final Foundation foundation;
        /** The columns the build may change when it takes away cut trees. */
        final Box columns;
        Step next = Step.BEFORE_FIRST_BLOCK;
        /** Whether statistics time this build: world generation and recovery at load, not a test placement or an operator's retry. */
        boolean timed;
        /** The step this build last stopped at; reaching it again means go on. */
        @Nullable
        Step pausedAt;
        long nanos;

        Job(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template, Foundation foundation, Box columns) {
            this.world = world;
            this.ledger = ledger;
            this.placement = placement;
            this.type = type;
            this.template = template;
            this.foundation = foundation;
            this.columns = columns;
            this.timed = !placement.test();
        }
    }

    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final BooleanSupplier pausePoints;
    private final Map<Long, Job> paused = new LinkedHashMap<>();
    private final List<Long> resumeRequests = new ArrayList<>();

    /**
     * @param pausePoints whether the developer pause points are on; read at each step
     * @param completion  told about each placement once it is complete and its markers are handed off
     */
    public PlacementBuilder(GenerationStats stats, DiagnosticLog log, BooleanSupplier pausePoints, Completion completion) {
        this.stats = stats;
        this.log = log;
        this.pausePoints = pausePoints;
        this.completion = completion;
    }

    /** Told about each placement once it is complete and its markers are handed off (the clash monitor). */
    public interface Completion {
        void completed(World world, PlacementLedger ledger, Placement placement);
    }

    private final Completion completion;

    /**
     * Builds and finishes the placement, or with pause points on, builds it up to its first stop.
     * Statistics count no test placement.
     *
     * @param foundation the foundation the planner worked out for this placement; its boxes are
     *                   part of the placement's terrain-change space
     * @param columns    the columns the build may change when it takes away cut trees: the
     *                   population area during world generation ({@link #populationColumns}),
     *                   otherwise the footprint ({@link #footprintColumns})
     * @return the step the build stopped at: {@link Step#FINISHED} unless pause points are on
     */
    Step build(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template, Foundation foundation,
               Box columns) {
        return run(new Job(world, ledger, placement, type, template, foundation, columns));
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
            goOn(job);
            ran++;
        }
    }

    /**
     * Rebuilds a recorded unfinished placement's build after a restart, or a suspended one's for an
     * operator's retry, and lets it go on when the world still holds what the build expects: paused
     * at its recorded step with pause points on, to the end with them off. Nothing is written when
     * the check fails; the placement is suspended instead.
     *
     * @return the step the build stopped at, or null when the placement was suspended
     */
    @Nullable
    public Step recover(World world, PlacementLedger ledger, Placement placement, StructureType type, Template template) {
        Step step;
        try {
            step = placement.progress().isEmpty() ? null : Step.valueOf(placement.progress());
        } catch (IllegalArgumentException e) {
            step = null;
        }
        TemplateView view = template.view(placement.libraryRotation());
        Job job = new Job(world, ledger, placement, type, template,
                Foundation.fromRecord(placement.foundation(), view, placement.anchorX(), placement.anchorY(), placement.anchorZ()),
                footprintColumns(placement, template));
        boolean retried = placement.state() == PlacementState.SUSPENDED;
        if (retried) {
            // An operator's retry is not world generation; its outcome is counted by the statistics' own rule.
            job.timed = false;
        }
        if (step == null || step == Step.FINISHED) {
            suspend(job, "interrupted", "its build stopped without recording where it stood, as after a crash or a forced stop");
            return null;
        }
        if (!BuiltBlocks.sameTemplate(template, placement)) {
            suspend(job, "template changed", "its template " + template.id() + " is not the one it was planned with");
            return null;
        }
        job.next = step;
        job.pausedAt = step;
        if (retried) {
            ledger.setState(placement, step == Step.BEFORE_FIRST_BLOCK ? PlacementState.APPROVED : PlacementState.UNDER_CONSTRUCTION, "");
        }
        if (pausePoints.getAsBoolean()) {
            String changed = changedBlock(job);
            if (changed != null) {
                suspend(job, "world changed", changed);
                return null;
            }
            paused.put(placement.id(), job);
            log.buildChecked(placement.id(), type.id(), step.label);
            return step;
        }
        return goOn(job);
    }

    /** Checks that the world still holds what the paused build expects, then runs it on. */
    @Nullable
    private Step goOn(Job job) {
        String changed = changedBlock(job);
        if (changed != null) {
            suspend(job, "world changed", changed);
            return null;
        }
        Step stop = run(job);
        return job.placement.state() == PlacementState.SUSPENDED ? null : stop;
    }

    /**
     * Where the world no longer holds what the build has written or will write over, as a short
     * text, or null when it still does: every template block already written is still that block,
     * every foundation cell already filled holds the foundation block, every clear-space cell that
     * holds no written template block is air (entrance route cells are left to the access
     * recheck), and the cells the remaining steps will write over have the fingerprint recorded
     * when the build stopped.
     */
    @Nullable
    private static String changedBlock(Job job) {
        Placement p = job.placement;
        int written = blocksWrittenBefore(job.template, job.next);
        if (written > 0) {
            TemplateTransform transform = job.template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
            java.util.Set<BlockPos> ownBlocks = new java.util.HashSet<>();
            List<TemplateBlock> blocks = job.template.blocks();
            for (int i = 0; i < written; i++) {
                TemplateBlock b = blocks.get(i);
                if (b.air()) {
                    continue;
                }
                BlockPos at = new BlockPos(transform.worldX(b.x(), b.z()), transform.worldY(b.y()), transform.worldZ(b.x(), b.z()));
                ownBlocks.add(at);
                if (job.world.getBlockState(at).getBlock() != b.state().getBlock()) {
                    return "the template block at " + xyz(at) + " is " + job.world.getBlockState(at).getBlock().getRegistryName() + " now";
                }
            }
            Rotation rotation = Rotations.toMinecraft(p.libraryRotation());
            for (Foundation.Fill fill : job.foundation.fills()) {
                net.minecraft.block.Block expected = foundationBlock(fill.bottom, rotation).getBlock();
                for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                    BlockPos at = new BlockPos(fill.box.minX(), y, fill.box.minZ());
                    if (job.world.getBlockState(at).getBlock() != expected) {
                        return "the foundation block at " + xyz(at) + " is " + job.world.getBlockState(at).getBlock().getRegistryName() + " now";
                    }
                }
            }
            VolumeSet routes = VolumeSet.of(p.accessRoutes());
            for (Box box : job.template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ()).boxes()) {
                for (BlockPos at : BlockPos.getAllInBox(new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
                    if (!ownBlocks.contains(at) && !routes.contains(at.getX(), at.getY(), at.getZ()) && !job.world.isAirBlock(at)) {
                        return "the cleared cell at " + xyz(at) + " holds " + job.world.getBlockState(at).getBlock().getRegistryName() + " now";
                    }
                }
            }
        }
        if (fingerprint(job) != p.fingerprint()) {
            return "a block the build has still to write over changed";
        }
        return null;
    }

    /**
     * How many of the template's blocks, in order, are written before the given step: the one rule
     * for both the writing and the checks.
     */
    private static int blocksWrittenBefore(Template template, Step step) {
        switch (step) {
            case BEFORE_FIRST_BLOCK:
                return 0;
            case HALFWAY:
                return template.blocks().size() / 2;
            default:
                return template.blocks().size();
        }
    }

    /**
     * A fingerprint of the cells the build's remaining steps will write over, taken from the world:
     * before the first block, every cell of the terrain-change space and every template block
     * position; halfway, the positions of the template blocks still to write, except clear-space
     * cells outside the entrance routes (those are checked to be air); before the checks, none.
     */
    private static long fingerprint(Job job) {
        Placement p = job.placement;
        long h = EMPTY_FINGERPRINT;
        if (job.next == Step.BEFORE_CHECKS || job.next == Step.FINISHED) {
            return h;
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        if (job.next == Step.BEFORE_FIRST_BLOCK) {
            for (Box box : p.terrainChangeSpace().boxes()) {
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    for (int y = box.minY(); y <= box.maxY(); y++) {
                        for (int z = box.minZ(); z <= box.maxZ(); z++) {
                            h = mix(h, x, y, z, net.minecraft.block.Block.getStateId(job.world.getBlockState(at.setPos(x, y, z))));
                        }
                    }
                }
            }
        }
        TemplateTransform transform = job.template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        VolumeSet clear = job.template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        List<TemplateBlock> blocks = job.template.blocks();
        for (int i = blocksWrittenBefore(job.template, job.next); i < blocks.size(); i++) {
            TemplateBlock b = blocks.get(i);
            int x = transform.worldX(b.x(), b.z());
            int y = transform.worldY(b.y());
            int z = transform.worldZ(b.x(), b.z());
            if (b.air() || (job.next == Step.HALFWAY && clear.contains(x, y, z) && !routes.contains(x, y, z))) {
                continue;
            }
            h = mix(h, x, y, z, net.minecraft.block.Block.getStateId(job.world.getBlockState(at.setPos(x, y, z))));
        }
        return h;
    }

    private static long mix(long h, int x, int y, int z, int state) {
        h = (h ^ x) * 0x100000001b3L;
        h = (h ^ y) * 0x100000001b3L;
        h = (h ^ z) * 0x100000001b3L;
        return (h ^ state) * 0x100000001b3L;
    }

    private static String xyz(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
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
                    job.ledger.setProgress(job.placement, job.next.name(), fingerprint(job));
                    paused.put(job.placement.id(), job);
                    log.buildPaused(job.placement.id(), job.type.id(), job.next.label);
                    return job.next;
                }
                switch (job.next) {
                    case BEFORE_FIRST_BLOCK:
                        job.ledger.setState(job.placement, PlacementState.UNDER_CONSTRUCTION, "");
                        clearAndFound(job);
                        writeBlocks(job, 0, blocksWrittenBefore(job.template, Step.HALFWAY));
                        job.next = Step.HALFWAY;
                        break;
                    case HALFWAY:
                        writeBlocks(job, blocksWrittenBefore(job.template, Step.HALFWAY), blocksWrittenBefore(job.template, Step.BEFORE_CHECKS));
                        job.next = Step.BEFORE_CHECKS;
                        break;
                    default:
                        job.next = Step.FINISHED;
                        finish(job);
                        break;
                }
            }
            return Step.FINISHED;
        } finally {
            job.nanos += System.nanoTime() - start;
            if (job.next == Step.FINISHED && job.timed) {
                stats.buildTime(job.nanos);
            }
        }
    }

    private void clearAndFound(Job job) {
        Placement p = job.placement;
        TemplateView view = job.template.view(p.libraryRotation());
        clearSpaces(job.world, view.clear().offset(p.anchorX(), p.anchorY(), p.anchorZ()).boxes(), job.columns,
                view.preserve().offset(p.anchorX(), p.anchorY(), p.anchorZ()), log, p);
        Rotation rotation = Rotations.toMinecraft(p.libraryRotation());
        for (Foundation.Fill fill : job.foundation.fills()) {
            fill(job.world, fill, rotation);
        }
    }

    /** Writes the template's non-air blocks with indexes from {@code from} up to, not including, {@code to}. */
    private static void writeBlocks(Job job, int from, int to) {
        Placement p = job.placement;
        TemplateTransform transform = job.template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<TemplateBlock> blocks = job.template.blocks();
        for (int i = from; i < to; i++) {
            if (!blocks.get(i).air()) {
                write(job.world, pos, blocks.get(i), transform);
            }
        }
    }

    // The write steps both builders use: clear the clear spaces with what they cut, fill a foundation column, write a template block.

    /**
     * Clears the clear boxes, then takes away what they cut loose from trees ({@link CutTrees}),
     * reading and writing for that only inside the columns given, outside the preserve spaces and
     * only in loaded chunks, and logs what it took away.
     */
    static void clearSpaces(World world, Iterable<Box> boxes, Box columns, VolumeSet preserve, DiagnosticLog log, Placement p) {
        CutTrees.Cut cut = new CutTrees.Cut();
        for (Box box : boxes) {
            clear(world, box, cut);
        }
        CutTrees.Result r = CutTrees.remove(access(world, new CutTrees.Region(columns, preserve)), cut);
        log.treesCut(p.id(), p.structureType(), r.wood, r.leaves, r.leavesMarked, r.attached, r.groupsStanding, r.groupsAtEdge, r.stopped);
    }

    /** Turns every block of the box that is not air into air, and records each tree block it removed in {@code cut}. */
    private static void clear(World world, Box box, CutTrees.Cut cut) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    pos.setPos(x, y, z);
                    IBlockState state = world.getBlockState(pos);
                    if (!state.getBlock().isAir(state, world, pos)) {
                        cut.add(pos, state, world);
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
                    }
                }
            }
        }
    }

    /** The world as {@link CutTrees} may see and change it: inside the region given and in loaded chunks only. */
    private static CutTrees.Access access(World world, CutTrees.Region region) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return new CutTrees.Access() {
            @Override
            @Nullable
            public IBlockState get(int x, int y, int z) {
                if (!region.contains(x, y, z)) {
                    return null;
                }
                return LoadedChunks.state(world, pos.setPos(x, y, z));
            }

            @Override
            public void set(int x, int y, int z, IBlockState state) {
                // Never outside the region, whatever the caller asks.
                if (region.contains(x, y, z)) {
                    world.setBlockState(pos.setPos(x, y, z), state, FLAGS);
                }
            }

            @Override
            public IBlockAccess blocks() {
                return world;
            }
        };
    }

    /** The columns of the population area of the chunk at {@code chunkX}, {@code chunkZ}. */
    static Box populationColumns(int chunkX, int chunkZ) {
        return columnsOf(Box.ofSize(Box.populationAreaMin(chunkX), 0, Box.populationAreaMin(chunkZ), Box.POPULATION_AREA_SIZE, 1, Box.POPULATION_AREA_SIZE));
    }

    /** The whole height of the columns of a box. */
    static Box columnsOf(Box area) {
        return Box.between(area.minX(), 0, area.minZ(), area.maxX(), 255, area.maxZ());
    }

    /** The columns of a placement's template extent. */
    static Box footprintColumns(Placement p, Template template) {
        return columnsOf(template.view(p.libraryRotation()).extent().offset(p.anchorX(), p.anchorY(), p.anchorZ()));
    }

    /** Fills one foundation stretch with the block of the floor column above it. */
    static void fill(World world, Foundation.Fill fill, Rotation rotation) {
        IBlockState state = foundationBlock(fill.bottom, rotation);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
            world.setBlockState(pos.setPos(fill.box.minX(), y, fill.box.minZ()), state, FLAGS);
        }
    }

    /** Writes one non-air template block, turned, at its world position, with its block data. */
    static void write(World world, BlockPos.MutableBlockPos pos, TemplateBlock block, TemplateTransform transform) {
        Rotation rotation = Rotations.toMinecraft(transform.rotation());
        pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
        world.setBlockState(pos, block.state().withRotation(rotation), FLAGS);
        NBTTagCompound data = block.tileData();
        if (data != null) {
            TileEntity tile = world.getTileEntity(pos);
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

    /** The access recheck and the content check, then completion and the marker handoff. */
    private void finish(Job job) {
        Placement p = job.placement;
        BlockPos obstruction = obstruction(job.world, p, job.template, null);
        if (obstruction != null) {
            suspend(job, "access obstructed", "a block that the template does not place lies in an entrance route at "
                    + obstruction.getX() + " " + obstruction.getY() + " " + obstruction.getZ());
            return;
        }
        List<Marker> markers = MarkerHandoff.markersAt(job.template, p);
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
            // The ledger hands each marker off once: the claim is recorded before the handler runs.
            if (handler == null || !job.ledger.claimMarker(p, m.name())) {
                continue;
            }
            if (!p.test()) {
                stats.markerHandedOff();
            }
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            try {
                handler.onMarker(new MarkerContext(job.world, at, EnumFacing.byHorizontalIndex(m.facingIndex()), m.name(), job.type.id(), p.id()));
                log.markerHandedOff(p.id(), job.type.id(), m.name(), at.getX(), at.getY(), at.getZ());
            } catch (RuntimeException | LinkageError e) {
                log.markerFailed(p.id(), job.type.id(), m.name(), e);
            }
        }
        completion.completed(job.world, job.ledger, p);
    }

    /**
     * The first entrance-route cell, inside the area when one is given, that holds something other
     * than air or the block the template itself puts there, or null when every such cell is free.
     */
    @Nullable
    static BlockPos obstruction(World world, Placement p, Template template, @Nullable Box area) {
        if (p.accessRoutes().isEmpty()) {
            return null;
        }
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        Map<BlockPos, IBlockState> own = new HashMap<>();
        for (TemplateBlock block : template.blocks()) {
            int x = transform.worldX(block.x(), block.z());
            int y = transform.worldY(block.y());
            int z = transform.worldZ(block.x(), block.z());
            if (!block.air() && routes.contains(x, y, z)) {
                own.put(new BlockPos(x, y, z), block.state());
            }
        }
        for (Box whole : p.accessRoutes()) {
            Box route = area == null ? whole : whole.withinColumns(area);
            if (route == null) {
                continue;
            }
            for (BlockPos at : BlockPos.getAllInBoxMutable(new BlockPos(route.minX(), route.minY(), route.minZ()),
                    new BlockPos(route.maxX(), route.maxY(), route.maxZ()))) {
                if (world.isAirBlock(at)) {
                    continue;
                }
                IBlockState expected = own.get(at.toImmutable());
                if (expected == null || expected.getBlock() != world.getBlockState(at).getBlock()) {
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
    static boolean holdsContent(@Nullable TileEntity tile) {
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
        if (job.next == Step.FINISHED) {
            // Suspended by a check after every block was written: a retry starts at the checks,
            // where nothing is left to write over.
            job.ledger.setProgress(p, Step.BEFORE_CHECKS.name(), EMPTY_FINGERPRINT);
        }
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
