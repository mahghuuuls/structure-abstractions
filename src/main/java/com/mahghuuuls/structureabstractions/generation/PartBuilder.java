package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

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
import com.mahghuuuls.structureabstractions.ledger.BuildStamps;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ExplosionEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Builds placements in parts: when a population area populates, each placement with a pending
 * part there gets that part checked against the real blocks and, when it passes, written. A part
 * writes the clear spaces, the foundation and the template blocks that lie inside its population
 * area and nothing outside it. The check before writing suspends the placement, with the part and
 * the reason, and writes nothing of the part when:
 * <ul>
 * <li>a player or an explosion changed a block in the placement's reserved space inside the area
 * while the part was not built ("world changed"; recorded by the change watch below, since
 * natural decoration of the area cannot be told apart from a change by reading the blocks);</li>
 * <li>a chunk of the area is not new terrain ("old terrain");</li>
 * <li>for an underground placement, a block of its structure space, shell or cover in the area
 * no longer holds: air, a liquid, a fossil or a block that can fall ("ground changed");
 * tree wood holds as well;</li>
 * <li>for a placement on a floor below rock, a column has no natural floor in the approved range,
 * something else than open space or rock above it, or a liquid in or beside the structure ("ground
 * changed");</li>
 * <li>for a sky placement, a column has less than the approved free distance below it ("ground
 * changed");</li>
 * <li>a column's ground is a liquid, or lies outside the ground variation from the planned floor,
 * or needs a foundation deeper than the type allows (a trunk set into the ground aside, and up to {@link LostGround#MOST}
 * columns that lost their ground, which are built as planned), or a foundation the plan did not record that
 * would reach the space of another placement ("ground
 * changed");</li>
 * <li>an external structure was recorded where the part would write while it was pending: one
 * its mod builds without asking first, or one whose built extent grew ("world changed");</li>
 * <li>its structure type or template went away or changed ("missing definition", "template
 * changed").</li>
 * </ul>
 * After writing, the part's entrance routes are rechecked ("access obstructed"). When the last
 * part is written the placement's markers in loaded chunks are checked for content, the placement
 * is completed and its markers are handed off by the {@link MarkerHandoff}.
 * <p>
 * An operator's retry ({@link #retry}) runs the same check again on the real blocks, for the part
 * that failed and for the pending parts whose population went by while the placement was
 * suspended, and writes them when every one passes. The change watch keeps watching a part that
 * failed, so a retry never writes over what a player or an explosion changed while the placement
 * was suspended. A placement with a part not yet written where such a change was recorded is not
 * retried: what was changed cannot be told, and that part's check would always stop it; the
 * answer names release.
 */
public final class PartBuilder {

    private final PlacedTemplates templates;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final NewTerrainTracker newTerrain;
    private final MarkerHandoff handoff;
    private final BuildStamps stamps;
    private final PlacementBuilder.Listener listener;
    private final VanillaStructureIndex vanilla;

    public PartBuilder(PlacedTemplates templates, GenerationStats stats, DiagnosticLog log, NewTerrainTracker newTerrain, MarkerHandoff handoff,
                       BuildStamps stamps, PlacementBuilder.Listener listener, VanillaStructureIndex vanilla) {
        this.templates = templates;
        this.stats = stats;
        this.log = log;
        this.newTerrain = newTerrain;
        this.handoff = handoff;
        this.stamps = stamps;
        this.listener = listener;
        this.vanilla = vanilla;
    }

    /** Builds the pending parts in the population area of the populating chunk. A failure costs only its placement. */
    public void buildIn(World world, PlacementLedger ledger, int chunkX, int chunkZ) {
        for (Placement p : ledger.unbuiltPartsIn(chunkX, chunkZ)) {
            if (p.state() != PlacementState.APPROVED && p.state() != PlacementState.UNDER_CONSTRUCTION) {
                continue;
            }
            Part part = p.part(chunkX, chunkZ);
            if (part == null || part.state() != PartState.PENDING) {
                continue;
            }
            try {
                buildPart(world, ledger, p, part);
            } catch (RuntimeException e) {
                log.generationFailure(p.structureType(), e);
            }
        }
    }

    private void buildPart(World world, PlacementLedger ledger, Placement p, Part part) {
        long start = System.nanoTime();
        PlacedTemplates.Found found = templates.find(p);
        if (found.reason != null) {
            suspend(ledger, p, part, found.reason, found.detail);
            return;
        }
        StructureType type = templates.type(p);
        Template template = found.template;
        Box area = part.area();
        WorldTerrain terrain = new WorldTerrain(world, newTerrain, vanilla);
        Check check = check(terrain, ledger, p, part, type, template, area);
        if (check.reason != null) {
            suspend(ledger, p, part, check.reason, check.detail);
            return;
        }
        if (!recordGround(ledger, p, part, check)) {
            return;
        }
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        try {
            write(writer, p, template, check.foundation, area);
        } finally {
            writer.finish();
        }
        // A test placement's parts and those an operator's retry writes are not timed.
        if (!p.test()) {
            stats.partBuilt(p.mode(), System.nanoTime() - start);
        }
        finishPart(world, ledger, p, part, type, template, area);
    }

    /**
     * Records what the check found of the real ground: the foundation cells beyond the plan, the sea
     * floor under an island, or what is added beside the template. When that would reach another
     * placement's space, or leave the space reserved for it, the placement is suspended instead and
     * false is returned.
     */
    boolean recordGround(PlacementLedger ledger, Placement p, Part part, Check check) {
        Box outside = check.work == null ? null : ledger.recordWork(p, part.area(), check.work);
        if (outside != null) {
            suspend(ledger, p, part, "ground changed", "it would have to add blocks outside its reserved space, at " + outside);
            return false;
        }
        String inTheWay = check.island != null ? ledger.recordSeaFloor(p, check.island, check.extra)
                : check.extra.isEmpty() ? null : ledger.extendFoundation(p, check.extra);
        if (inTheWay != null) {
            suspend(ledger, p, part, "ground changed", "the ground is lower than planned and what is filled below it would reach " + inTheWay);
            return false;
        }
        return true;
    }

    /**
     * Writes every part of a test or requested placement now, in chunks the planner found loaded and decorated,
     * with the foundation it worked out from the real blocks. Each part is recorded built as it is
     * written.
     */
    void buildWhole(World world, PlacementLedger ledger, Placement p, StructureType type, Template template, Foundation foundation) {
        // One writer for all parts, so heights and light are worked out once.
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        try {
            buildWhole(writer, ledger, p, type, template, foundation);
        } finally {
            writer.finish();
        }
    }

    private void buildWhole(BlockWriter writer, PlacementLedger ledger, Placement p, StructureType type, Template template, Foundation foundation) {
        World world = writer.world;
        for (Part part : p.parts()) {
            if (p.state() == PlacementState.SUSPENDED) {
                return;
            }
            long start = System.nanoTime();
            write(writer, p, template, foundation, part.area());
            if (!p.test()) {
                stats.partBuilt(p.mode(), System.nanoTime() - start);
            }
            finishPart(world, ledger, p, part, type, template, part.area());
        }
    }

    /**
     * Records the written part, rechecks its entrance routes, and completes the placement after its
     * last part.
     */
    private void finishPart(World world, PlacementLedger ledger, Placement p, Part part, StructureType type, Template template, Box area) {
        listener.written(world, p, template, area);
        ledger.setPartState(p, part, PartState.BUILT);
        if (p.state() == PlacementState.APPROVED) {
            ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        }
        log.partWritten(p.id(), p.structureType(), part.chunkX(), part.chunkZ(), area.minX(), area.minZ(), area.maxX(), area.maxZ(), p.partsBuilt(),
                p.parts().size());
        BlockPos obstruction = PlacementBuilder.obstruction(world, p, template, area);
        if (obstruction != null) {
            suspend(ledger, p, null, "access obstructed", "a block that the template does not place lies in an entrance route at "
                    + xyz(obstruction));
            return;
        }
        if (p.partsBuilt() == p.parts().size()) {
            complete(world, ledger, p, type, template);
        }
    }

    /**
     * What a retry knows of a chunk without loading it: whether it is loaded, whether it has
     * populated, and whether it is in the save. A retry reads and writes a part's population area
     * only when its four chunks are loaded.
     */
    interface ChunkStatus {
        /** True when the chunk is loaded. */
        boolean loaded(int chunkX, int chunkZ);

        /** True when the chunk is loaded and has populated. */
        boolean populated(int chunkX, int chunkZ);

        /** True when the chunk is in the save, loaded or not. */
        boolean saved(int chunkX, int chunkZ);
    }

    private static ChunkStatus chunksOf(World world) {
        return new ChunkStatus() {
            @Override
            public boolean loaded(int chunkX, int chunkZ) {
                return LoadedChunks.get(world, chunkX, chunkZ) != null;
            }

            @Override
            public boolean populated(int chunkX, int chunkZ) {
                return LoadedChunks.populated(world, chunkX, chunkZ);
            }

            @Override
            public boolean saved(int chunkX, int chunkZ) {
                return LoadedChunks.saved(world, chunkX, chunkZ);
            }
        };
    }

    /** A population area spans its own chunk and the next one on each axis. */
    private static boolean areaLoaded(ChunkStatus chunks, Part part) {
        for (int cx = part.chunkX(); cx <= part.chunkX() + 1; cx++) {
            for (int cz = part.chunkZ(); cz <= part.chunkZ() + 1; cz++) {
                if (!chunks.loaded(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The answer when a chunk a retry needs is not loaded. */
    static final String STAND_NEAR = "stand near it, so the chunks of its parts are loaded, and retry";

    /** What a retry found before any block is written. */
    static final class Retry {
        /** Why the placement stays suspended with nothing changed, or null. */
        @Nullable
        final String refusal;
        /** True when the refusal is only for now: a chunk it needs is not loaded. */
        final boolean forNow;
        /** The part whose check failed now, or null. */
        @Nullable
        final Part failed;
        /** That part's failed check, or null. */
        @Nullable
        final Check failure;
        /** The parts to write now, in the placement's order, each with its passed check. */
        final List<Part> parts;
        final List<Check> checks;

        private Retry(@Nullable String refusal, boolean forNow, @Nullable Part failed, @Nullable Check failure, List<Part> parts,
                      List<Check> checks) {
            this.refusal = refusal;
            this.forNow = forNow;
            this.failed = failed;
            this.failure = failure;
            this.parts = parts;
            this.checks = checks;
        }

        static Retry refuse(String why) {
            return new Retry(why, false, null, null, new ArrayList<>(), new ArrayList<>());
        }

        static Retry standNear() {
            return new Retry(STAND_NEAR, true, null, null, new ArrayList<>(), new ArrayList<>());
        }
    }

    /**
     * Works out a retry of a suspended placement built in parts, reading no chunk that is not
     * loaded and changing nothing. The parts to write now are the failed ones and the pending ones
     * whose population went by while the placement was suspended; a pending part whose chunk has
     * not populated waits for its population, except for a requested placement, which is never built
     * by generation: its retry waits until the chunk of every unwritten part is decorated. It is refused, first, when a player or an explosion
     * changed a block in the space of a part not yet written, since that part's check would always
     * stop it, and when a chunk it needs is not loaded, including a saved chunk of a pending part,
     * whose population cannot be told without loading it. Every part to write is checked as before
     * it is first written; the first that fails is named.
     */
    static Retry planRetry(Terrain terrain, ChunkStatus chunks, PlacementLedger ledger, Placement p, StructureType type, Template template) {
        for (Part part : p.parts()) {
            if (part.state() != PartState.BUILT && !part.change().isEmpty()) {
                return Retry.refuse("a player or an explosion changed the space of its part " + part.chunkX() + " " + part.chunkZ() + " ("
                        + part.change() + "); release it instead");
            }
        }
        List<Part> now = new ArrayList<>();
        for (Part part : p.parts()) {
            if (part.state() == PartState.BUILT) {
                continue;
            }
            if (p.request() != null && !chunks.populated(part.chunkX(), part.chunkZ())) {
                return Retry.standNear();
            }
            if (part.state() == PartState.PENDING && !chunks.populated(part.chunkX(), part.chunkZ())) {
                if (!chunks.loaded(part.chunkX(), part.chunkZ()) && chunks.saved(part.chunkX(), part.chunkZ())) {
                    return Retry.standNear();
                }
                continue;
            }
            if (!areaLoaded(chunks, part)) {
                return Retry.standNear();
            }
            now.add(part);
        }
        List<Check> checks = new ArrayList<>();
        for (Part part : now) {
            Check check = check(terrain, ledger, p, part, type, template, part.area());
            if (check.reason != null) {
                return new Retry(null, false, part, check, new ArrayList<>(), new ArrayList<>());
            }
            checks.add(check);
        }
        return new Retry(null, false, null, null, now, checks);
    }

    /**
     * An operator's retry of a suspended placement built in parts; see {@link #planRetry}. A
     * placement suspended because an entrance route was blocked, and any requested one, has the
     * routes of its built parts checked again first; a requested one must also hold everything its
     * built parts did; and one suspended because a container held content before completion
     * needs its markers' chunks loaded. When every check passes, the parts are written, the
     * placement goes on and the pending parts are written as their chunks populate; a part that
     * fails suspends it again with the new reason. Nothing is written before every check passed.
     *
     * @return the answer for the operator
     */
    public String retry(World world, PlacementLedger ledger, Placement p) {
        String name = "Placement #" + p.id();
        PlacedTemplates.Found found = templates.find(p);
        if (found.reason != null) {
            return name + " stays suspended: " + found.detail + ".";
        }
        StructureType type = templates.type(p);
        Template template = found.template;
        ChunkStatus chunks = chunksOf(world);
        // The record of a requested placement and its chunks are saved apart, so after a crash a part recorded as built can be missing.
        if (p.stateReason().equals("access obstructed") || p.request() != null) {
            for (Part part : p.parts()) {
                if (part.state() != PartState.BUILT) {
                    continue;
                }
                if (!areaLoaded(chunks, part)) {
                    return name + " stays suspended for now: " + STAND_NEAR + ".";
                }
                BlockPos at = PlacementBuilder.obstruction(world, p, template, part.area());
                if (at != null) {
                    return name + " stays suspended (access obstructed): a block that the template does not place lies in an entrance route at "
                            + xyz(at) + ".";
                }
            }
        }
        if (p.stateReason().equals("content before completion")) {
            for (Marker m : MarkerHandoff.markersAt(template, p)) {
                if (!chunks.loaded(m.x() >> 4, m.z() >> 4)) {
                    return name + " stays suspended for now: " + STAND_NEAR + ".";
                }
            }
        }
        if (p.request() != null) {
            String changed = builtPartsChanged(p, template, BuiltBlocks.Blocks.in(world));
            if (changed != null) {
                return name + " stays suspended (" + p.stateReason() + "): " + changed + ", in a part recorded as built; put that right and retry, or"
                        + " release it instead.";
            }
        }
        Retry plan = planRetry(new WorldTerrain(world, newTerrain, vanilla), chunks, ledger, p, type, template);
        if (plan.refusal != null) {
            return name + " stays suspended" + (plan.forNow ? " for now" : "") + ": " + plan.refusal + ".";
        }
        if (plan.failed != null) {
            suspend(ledger, p, plan.failed, plan.failure.reason, plan.failure.detail);
            return name + " stays suspended (" + plan.failure.reason + "): part " + plan.failed.chunkX() + " " + plan.failed.chunkZ() + ": "
                    + plan.failure.detail + ("world changed".equals(plan.failure.reason) ? "; release it instead." : ".");
        }
        for (int i = 0; i < plan.parts.size(); i++) {
            if (!recordGround(ledger, p, plan.parts.get(i), plan.checks.get(i))) {
                return name + " stays suspended (" + p.stateReason() + "); the log says why.";
            }
        }
        ledger.setState(p, p.partsBuilt() > 0 ? PlacementState.UNDER_CONSTRUCTION : PlacementState.APPROVED, "");
        log.partsRetried(p.id(), p.structureType(), plan.parts.size(), p.parts().size() - p.partsBuilt() - plan.parts.size());
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        try {
            for (int i = 0; i < plan.parts.size() && p.state() != PlacementState.SUSPENDED; i++) {
                Part part = plan.parts.get(i);
                write(writer, p, template, plan.checks.get(i).foundation, part.area());
                finishPart(world, ledger, p, part, type, template, part.area());
            }
            if (plan.parts.isEmpty() && p.partsBuilt() == p.parts().size()) {
                complete(world, ledger, p, type, template);
            }
        } catch (RuntimeException | LinkageError e) {
            // A failure costs only this placement. It is suspended again, so the operator can retry or release it; the parts already
            // written stay recorded as built. A part that failed halfway may hold blocks that its own check takes for changed ground;
            // the retry then says so, and the placement can only be released.
            log.generationFailure(p.structureType(), e);
            if (p.completed()) {
                // Completed before the failure: its blocks are in place, so it stays completed; the log says which markers were handed off.
                return name + " completed; a failure after its completion, and which markers were handed off, are in the log.";
            }
            if (p.state() != PlacementState.SUSPENDED) {
                suspend(ledger, p, null, "interrupted", "its retry failed while its parts were written: " + e);
            }
            return name + " stays suspended (interrupted): its retry failed while its parts were written; " + p.partsBuilt() + " of "
                    + p.parts().size() + " part(s) are built; the log says why.";
        } finally {
            writer.finish();
        }
        if (p.state() == PlacementState.SUSPENDED) {
            return name + " stays suspended (" + p.stateReason() + "); the log says why.";
        }
        if (p.completed()) {
            return name + " completed.";
        }
        return name + " goes on: " + plan.parts.size() + " part(s) written now; " + p.partsPending()
                + " part(s) are written as their chunks populate.";
    }

    /** Where the world does not hold what the parts recorded as built did, or null when it does; see {@link BuiltBlocks#changed}. */
    @Nullable
    static String builtPartsChanged(Placement p, Template template, BuiltBlocks.Blocks world) {
        return BuiltBlocks.changed(template, p, template.blocks().size(), at -> {
            Part part = p.part(Box.populationAreaChunk(at.getX()), Box.populationAreaChunk(at.getZ()));
            return part != null && part.state() == PartState.BUILT;
        }, world);
    }

    /** What the check before writing found: a reason with its detail, or what is to be filled beside the template. */
    static final class Check {
        @Nullable
        final String reason;
        final String detail;
        final Foundation foundation;
        /** Cells to fill that the plan did not reserve, where the real ground is lower but within the depth. */
        final VolumeSet extra;
        /** The sea floor under an island's part; null for any other placement. */
        @Nullable
        final IslandRecord island;
        /** What the part really adds beside the template; null when its mode adds nothing. */
        @Nullable
        final SiteWork work;

        Check(@Nullable String reason, String detail, Foundation foundation, VolumeSet extra) {
            this(reason, detail, foundation, extra, null, null);
        }

        private Check(@Nullable String reason, String detail, Foundation foundation, VolumeSet extra, @Nullable IslandRecord island,
                      @Nullable SiteWork work) {
            this.island = island;
            this.work = work;
            this.reason = reason;
            this.detail = detail;
            this.foundation = foundation;
            this.extra = extra;
        }

        /** Nothing in the way, and no foundation to write. */
        static Check pass() {
            return new Check(null, "", Foundation.NONE, VolumeSet.empty());
        }

        /** The part of an island fits the sea floor that is there. */
        static Check island(IslandRecord real, VolumeSet extra) {
            return new Check(null, "", Foundation.NONE, extra, real, null);
        }

        /** The part fits, with this added beside the template. */
        static Check work(SiteWork real) {
            return new Check(null, "", Foundation.NONE, VolumeSet.empty(), null, real);
        }

        /** The same with this added beside the template. */
        Check with(SiteWork real) {
            return new Check(reason, detail, foundation, extra, island, real);
        }

        static Check fail(String reason, String detail) {
            return new Check(reason, detail, Foundation.NONE, VolumeSet.empty());
        }
    }

    /** The check of a part's real blocks before it is written; see the class description. */
    static Check check(Terrain terrain, PlacementLedger ledger, Placement p, Part part, StructureType type, Template template, Box area) {
        if (!part.change().isEmpty()) {
            return Check.fail("world changed", part.change());
        }
        String external = ledger.externalIn(writtenIn(p, area));
        if (external != null) {
            return Check.fail("world changed", external + " was recorded in its space while the part was pending");
        }
        // Where only what the mode reads around the extent meets the area, that is checked too.
        SiteMode mode = SiteMode.of(p.mode(), terrain);
        TemplateView view = template.view(p.libraryRotation());
        Box columns = mode.columns(p, view).withinColumns(area);
        Box slope = p.slope() == 0 ? null : SoftSlope.columns(p, view).withinColumns(area);
        Check old = oldTerrain(terrain, columns);
        old = old == null ? oldTerrain(terrain, slope) : old;
        if (old != null) {
            return old;
        }
        Check found = columns == null ? Check.pass() : mode.check(terrain, p, template, columns, area);
        // The rules of the mode never see the land beside the structure: whatever lies there, the slope leaves it out.
        return found.reason != null || slope == null ? found : found.with(SoftSlope.work(terrain, p, template, slope));
    }

    /** The failure when a chunk under the columns is not new terrain, or null. */
    @Nullable
    private static Check oldTerrain(Terrain terrain, @Nullable Box columns) {
        if (columns == null) {
            return null;
        }
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                if (!terrain.isNewTerrain(cx, cz)) {
                    return Check.fail("old terrain", "chunk " + cx + " " + cz + " was not generated while the library was active");
                }
            }
        }
        return null;
    }

    /** What a part may write: the placement's structure and terrain-change space inside the area's columns. */
    static VolumeSet writtenIn(Placement p, Box area) {
        List<Box> boxes = new java.util.ArrayList<>();
        for (Box b : p.structureSpace().union(p.terrainChangeSpace()).boxes()) {
            Box in = b.withinColumns(area);
            if (in != null) {
                boxes.add(in);
            }
        }
        return VolumeSet.of(boxes);
    }

    private static boolean inColumns(Box area, int x, int z) {
        return x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ();
    }

    /** What a part writes, in order; the world writes it, and a test can record it. */
    interface Writes {
        /**
         * Turns the blocks of the clear boxes that are not air into air, then takes away what they
         * cut loose from trees, inside the area's columns ({@link CutTrees}).
         */
        void clearSpaces(List<Box> boxes, Box area);

        /** Fills one foundation stretch. */
        void fill(Foundation.Fill fill);

        /** Fills a stretch of one column under an island, or of the other site work. */
        void add(Box column, IBlockState state);

        /** Writes one non-air template block. */
        void block(TemplateBlock block, TemplateTransform transform);
    }

    /**
     * Hands a part's writes to {@code out}: the clear spaces with what they cut, the foundation, what else is added beside the template, and the
     * non-air template blocks, each only where it lies inside the area's columns, in that order.
     */
    static void writePart(Placement p, Template template, Foundation foundation, Box area, Writes out) {
        List<Box> clear = new ArrayList<>();
        for (Box box : template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ()).boxes()) {
            Box b = box.withinColumns(area);
            if (b != null) {
                clear.add(b);
            }
        }
        for (Box box : p.work().dug()) {
            Box b = box.withinColumns(area);
            if (b != null) {
                clear.add(b);
            }
        }
        out.clearSpaces(clear, area);
        for (Foundation.Fill fill : foundation.fills()) {
            if (inColumns(area, fill.box.minX(), fill.box.minZ())) {
                out.fill(fill);
            }
        }
        BuiltBlocks.added(p, template, area, (column, state) -> {
            if (state != null) {
                out.add(column, state);
            }
        });
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        for (TemplateBlock block : template.blocks().in(transform.toTemplate(area))) {
            if (!block.air()) {
                out.block(block, transform);
            }
        }
    }

    /** Writes the part of that area. */
    void write(BlockWriter writer, Placement p, Template template, Foundation foundation, Box area) {
        Rotation rotation = Rotations.toMinecraft(p.libraryRotation());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        OpenEdges edges = OpenEdges.before(writer, p, template, area);
        Powered powered = Powered.of(writer, p, template, area);
        StillLiquids liquids = StillLiquids.before(writer, p, area, powered.passesOn());
        boolean written = false;
        try {
            writePart(p, template, foundation, area, new Writes() {
                @Override
                public void clearSpaces(List<Box> boxes, Box columns) {
                    PlacementBuilder.clearSpaces(writer, boxes, PlacementBuilder.columnsOf(columns),
                            template.view(p.libraryRotation()).preserve().offset(p.anchorX(), p.anchorY(), p.anchorZ()), log, p);
                }

                @Override
                public void fill(Foundation.Fill fill) {
                    PlacementBuilder.fill(writer, fill, rotation);
                }

                @Override
                public void add(Box column, IBlockState state) {
                    for (int y = column.minY(); y <= column.maxY(); y++) {
                        writer.set(pos.setPos(column.minX(), y, column.minZ()), state);
                    }
                }

                @Override
                public void block(TemplateBlock block, TemplateTransform transform) {
                    writer.write(pos, block, transform, true);
                }
            });
            written = true;
        } finally {
            edges.putBack(written);
        }
        if (powered.tellCarriers()) {
            edges.putBack(true);
        }
        powered.settleLamps();
        liquids.settle();
        if (p.partsBuilt() == p.parts().size() - 1) {
            // This part completes the placement: the handlers of its markers find a finished world.
            writer.finish();
        }
    }

    /**
     * Completes a placement whose last part is written: a container at a marker in a loaded chunk
     * that already holds content suspends it; otherwise it is completed and its markers are
     * handed off or queued.
     */
    private void complete(World world, PlacementLedger ledger, Placement p, StructureType type, Template template) {
        List<Marker> markers = MarkerHandoff.markersAt(template, p);
        for (Marker m : markers) {
            BlockPos at = new BlockPos(m.x(), m.y(), m.z());
            net.minecraft.world.chunk.Chunk chunk = LoadedChunks.get(world, at.getX() >> 4, at.getZ() >> 4);
            if (p.markersHandedOff().contains(m.name())) {
                // Filled by its own handler when the build completed in an earlier run.
                continue;
            }
            if (chunk != null && PlacementBuilder.holdsContent(chunk.getTileEntity(at, net.minecraft.world.chunk.Chunk.EnumCreateEntityType.CHECK))) {
                suspend(ledger, p, null, "content before completion", "the container at marker " + m.name() + " at " + xyz(at)
                        + " held content before the placement was complete");
                return;
            }
        }
        stamps.complete(world, ledger, p);
        // Statistics count no test placement; they count each placement's first outcome in a run once.
        if (!p.test()) {
            stats.completed(p.dimension(), p.id());
        }
        handoff.completed(world, ledger, p, type, template);
        listener.completed(world, ledger, p);
    }

    /** Suspends the placement; the part that failed its check, when there is one, is recorded failed. */
    private void suspend(PlacementLedger ledger, Placement p, @Nullable Part part, String reason, String detail) {
        if (part != null) {
            ledger.setPartState(p, part, PartState.FAILED);
        }
        ledger.setState(p, PlacementState.SUSPENDED, reason);
        if (!p.test()) {
            stats.suspended(p.dimension(), p.id());
        }
        log.placementSuspended(p.id(), p.structureType(), p.anchorX(), p.anchorY(), p.anchorZ(), reason,
                (part == null ? "" : "part " + part.chunkX() + " " + part.chunkZ() + ": ") + detail);
    }

    // The change watch: player and explosion changes in the reserved space of a part not built yet, pending or failed.

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlace(BlockEvent.PlaceEvent event) {
        BlockPos at = event.getPos();
        changed(event.getWorld(), at, "a player placed " + event.getPlacedBlock().getBlock().getRegistryName() + " at " + xyz(at));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        BlockPos at = event.getPos();
        changed(event.getWorld(), at, "a player broke " + event.getState().getBlock().getRegistryName() + " at " + xyz(at));
    }

    /** Blocks an explosion listed in the space of a part not built yet, with what they were, checked at the end of the tick. */
    private final List<Object[]> blasted = new java.util.ArrayList<>();

    /**
     * An explosion lists every position its blast reaches, air included, and also when it breaks
     * nothing (with mob griefing off, for example). So the blocks it lists in the space of a part
     * not built yet are remembered, and only those it really changed count, at the end of the tick.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onExplosion(ExplosionEvent.Detonate event) {
        World world = event.getWorld();
        if (world.isRemote) {
            return;
        }
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return;
        }
        for (BlockPos at : event.getAffectedBlocks()) {
            IBlockState before = LoadedChunks.state(world, at);
            if (before != null && before.getMaterial() != net.minecraft.block.material.Material.AIR && inUnbuiltSpace(ledger, at)) {
                blasted.add(new Object[] {world, at.toImmutable(), before});
            }
        }
    }

    /** Records the changes of this tick's explosions. Called at the end of each server tick. */
    public void tick() {
        if (blasted.isEmpty()) {
            return;
        }
        List<Object[]> now = new java.util.ArrayList<>(blasted);
        blasted.clear();
        for (Object[] b : now) {
            World world = (World) b[0];
            BlockPos at = (BlockPos) b[1];
            IBlockState after = LoadedChunks.state(world, at);
            if (after != null && after != b[2]) {
                changed(world, at, "an explosion removed " + ((IBlockState) b[2]).getBlock().getRegistryName() + " at " + xyz(at));
            }
        }
    }

    /** Forgets this tick's explosions at the end of a server run. */
    public void reset() {
        blasted.clear();
    }

    private static boolean inUnbuiltSpace(PlacementLedger ledger, BlockPos at) {
        for (Placement p : ledger.unbuiltPartsIn(Box.populationAreaChunk(at.getX()), Box.populationAreaChunk(at.getZ()))) {
            if (p.holdsSpace() && p.everything().contains(at.getX(), at.getY(), at.getZ())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records a change at a position for every part not built yet, pending or failed, whose
     * population area and reserved space hold it. Reads no chunk.
     */
    void changed(World world, BlockPos at, String change) {
        if (world.isRemote) {
            return;
        }
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return;
        }
        int cx = Box.populationAreaChunk(at.getX());
        int cz = Box.populationAreaChunk(at.getZ());
        for (Placement p : ledger.unbuiltPartsIn(cx, cz)) {
            if (!p.holdsSpace() || !p.everything().contains(at.getX(), at.getY(), at.getZ())) {
                continue;
            }
            Part part = p.part(cx, cz);
            if (part != null && ledger.recordPartChange(p, part, change)) {
                log.partChange(p.id(), p.structureType(), cx, cz, change);
            }
        }
    }

    private static String xyz(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }
}
