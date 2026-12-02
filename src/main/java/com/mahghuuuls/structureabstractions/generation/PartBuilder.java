package com.mahghuuuls.structureabstractions.generation;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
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
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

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
 * while the part was pending ("world changed"; recorded by the change watch below, since natural
 * decoration of the area cannot be told apart from a change by reading the blocks);</li>
 * <li>a chunk of the area is not new terrain ("old terrain");</li>
 * <li>for an underground placement, a block of its structure space, shell or cover in the area
 * no longer holds: air, a liquid, a fossil or a block that can fall ("ground changed");</li>
 * <li>a column's ground is a liquid, or lies outside the ground variation from the planned floor,
 * or needs a foundation deeper than the type allows, or a foundation the plan did not record that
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
 */
public final class PartBuilder {

    private final DefinitionRegistry definitions;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final NewTerrainTracker newTerrain;
    private final MarkerHandoff handoff;
    private final PlacementBuilder.Completion completion;
    private final VanillaStructureIndex vanilla = new VanillaStructureIndex();

    public PartBuilder(DefinitionRegistry definitions, GenerationStats stats, DiagnosticLog log, NewTerrainTracker newTerrain, MarkerHandoff handoff,
                       PlacementBuilder.Completion completion) {
        this.definitions = definitions;
        this.stats = stats;
        this.log = log;
        this.newTerrain = newTerrain;
        this.handoff = handoff;
        this.completion = completion;
    }

    /** Builds the pending parts in the population area of the populating chunk. A failure costs only its placement. */
    public void buildIn(World world, PlacementLedger ledger, int chunkX, int chunkZ) {
        for (Placement p : ledger.pendingPartsIn(chunkX, chunkZ)) {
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
        StructureType type = definitions.get(p.structureType());
        Template template = definitions.template(p.structureType(), p.template());
        if (type == null || template == null) {
            suspend(ledger, p, part, "missing definition", "its structure type or template is not registered now");
            return;
        }
        if (!BuiltBlocks.sameTemplate(template, p)) {
            suspend(ledger, p, part, "template changed", "its template " + template.id() + " is not the one it was planned with");
            return;
        }
        Box area = part.area();
        WorldTerrain terrain = new WorldTerrain(world, newTerrain, vanilla);
        Check check = check(terrain, ledger, p, part, type, template, area);
        if (check.reason != null) {
            suspend(ledger, p, part, check.reason, check.detail);
            return;
        }
        if (!check.extra.isEmpty()) {
            String inTheWay = ledger.extendFoundation(p, check.extra);
            if (inTheWay != null) {
                suspend(ledger, p, part, "ground changed", "the ground is lower than planned and its foundation would reach " + inTheWay);
                return;
            }
        }
        write(world, p, template, check.foundation, area);
        finishPart(world, ledger, p, part, type, template, area, start);
    }

    /**
     * Writes every part of a test placement now, in chunks the planner found loaded and decorated,
     * with the foundation it worked out from the real blocks. Each part is recorded built as it is
     * written.
     */
    void buildWhole(World world, PlacementLedger ledger, Placement p, StructureType type, Template template, Foundation foundation) {
        for (Part part : p.parts()) {
            if (p.state() == PlacementState.SUSPENDED) {
                return;
            }
            long start = System.nanoTime();
            write(world, p, template, foundation, part.area());
            finishPart(world, ledger, p, part, type, template, part.area(), start);
        }
    }

    /** Records the written part, rechecks its entrance routes, and completes the placement after its last part. */
    private void finishPart(World world, PlacementLedger ledger, Placement p, Part part, StructureType type, Template template, Box area,
                            long start) {
        ledger.setPartState(p, part, PartState.BUILT);
        if (p.state() == PlacementState.APPROVED) {
            ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        }
        if (!p.test()) {
            // Statistics count world generation only.
            stats.partBuilt(System.nanoTime() - start);
        }
        log.partWritten(p.id(), p.structureType(), part.chunkX(), part.chunkZ(), area.minX(), area.minZ(), area.maxX(), area.maxZ(), p.partsBuilt(),
                p.parts().size());
        BlockPos obstruction = PlacementBuilder.obstruction(world, p, template, area);
        if (obstruction != null) {
            suspend(ledger, p, null, "access obstructed", "a block that the template does not place lies in an entrance route at "
                    + obstruction.getX() + " " + obstruction.getY() + " " + obstruction.getZ());
            return;
        }
        if (p.partsBuilt() == p.parts().size()) {
            complete(world, ledger, p, type, template);
        }
    }

    /** What the check before writing found: a reason with its detail, or the foundation to write. */
    static final class Check {
        @Nullable
        final String reason;
        final String detail;
        final Foundation foundation;
        /** Foundation cells the plan did not record, where the real ground is lower but within the depth. */
        final VolumeSet extra;

        Check(@Nullable String reason, String detail, Foundation foundation, VolumeSet extra) {
            this.reason = reason;
            this.detail = detail;
            this.foundation = foundation;
            this.extra = extra;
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
        TemplateView view = template.view(p.libraryRotation());
        Box extent = view.extent().offset(p.anchorX(), 0, p.anchorZ());
        // An underground placement's part checks the rock of its shell too, also where the shell alone meets the area.
        Box columns = (p.mode() == StructureTypeSpec.PlacementMode.UNDERGROUND
                ? extent.union(UndergroundFit.shellColumns(p.structureSpace().boxes(), p.planShell()))
                : extent).withinColumns(area);
        if (columns == null) {
            return new Check(null, "", Foundation.NONE, VolumeSet.empty());
        }
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                if (!terrain.isNewTerrain(cx, cz)) {
                    return Check.fail("old terrain", "chunk " + cx + " " + cz + " was not generated while the library was active");
                }
            }
        }
        if (p.mode() == StructureTypeSpec.PlacementMode.UNDERGROUND) {
            String open = notSolid(terrain, p, view, area);
            return open == null ? new Check(null, "", Foundation.NONE, VolumeSet.empty()) : Check.fail("ground changed", open);
        }
        // Checked against the settings the placement was approved with, not the type's present ones.
        int[] band = CandidatePlanner.groundBand(p.planHillsideExcavation(), p.anchorY() + template.declarations().groundLevel(),
                p.planGroundVariation());
        int low = band[0];
        int high = band[1];
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int g = terrain.groundHeight(x, z, p.planAllowWater());
                if (g == Terrain.LIQUID) {
                    return Check.fail("ground changed", "the column at " + x + " " + z + " is topped by a liquid");
                }
                if (g < low || g > high) {
                    return Check.fail("ground changed", "the ground at " + x + " " + z + " is at y " + g + ", outside y " + low + " to " + high
                            + " planned for it");
                }
            }
        }
        Box inArea = area;
        Foundation foundation = CandidatePlanner.foundation(terrain, view, p.anchorX(), p.anchorY(), p.anchorZ(), p.planFoundationDepth(),
                (x, z) -> x >= inArea.minX() && x <= inArea.maxX() && z >= inArea.minZ() && z <= inArea.maxZ());
        if (foundation == null) {
            return Check.fail("ground changed", "a floor column has no ground within the foundation depth of " + p.planFoundationDepth());
        }
        List<Box> extra = new java.util.ArrayList<>();
        for (Foundation.Fill fill : foundation.fills()) {
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                if (!p.foundation().contains(fill.box.minX(), y, fill.box.minZ())) {
                    extra.add(Box.between(fill.box.minX(), y, fill.box.minZ(), fill.box.minX(), y, fill.box.minZ()));
                }
            }
        }
        return new Check(null, "", foundation, VolumeSet.of(extra));
    }

    /**
     * For an underground placement: the first block of its structure space, shell and cover inside
     * the area's columns that does not hold, or null. The space, shell and cover are those the
     * placement was approved with.
     */
    @Nullable
    static String notSolid(Terrain terrain, Placement p, TemplateView view, Box area) {
        List<Box> space = view.structureSpace().offset(p.anchorX(), 0, p.anchorZ()).boxes();
        for (Box g : UndergroundFit.guarded(space, p.anchorY(), p.planShell(), p.planCover())) {
            Box in = g.withinColumns(area);
            if (in == null) {
                continue;
            }
            for (int x = in.minX(); x <= in.maxX(); x++) {
                for (int z = in.minZ(); z <= in.maxZ(); z++) {
                    for (int y = in.minY(); y <= in.maxY(); y++) {
                        if (!UndergroundFit.holds(terrain::undergroundKind, x, y, z)) {
                            return "the block at " + x + " " + y + " " + z + " is " + terrain.undergroundKind(x, y, z).name().toLowerCase(Locale.ROOT)
                                    + ", not solid ground";
                        }
                    }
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
        /** Turns the box's blocks that are not air into air. */
        void clear(Box box);

        /** Fills one foundation stretch. */
        void fill(Foundation.Fill fill);

        /** Writes one non-air template block. */
        void block(TemplateBlock block, TemplateTransform transform);
    }

    /**
     * Hands a part's writes to {@code out}: the clear spaces, the foundation and the non-air
     * template blocks, each only where it lies inside the area's columns, in that order.
     */
    static void writePart(Placement p, Template template, Foundation foundation, Box area, Writes out) {
        for (Box box : template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ()).boxes()) {
            Box b = box.withinColumns(area);
            if (b != null) {
                out.clear(b);
            }
        }
        for (Foundation.Fill fill : foundation.fills()) {
            if (inColumns(area, fill.box.minX(), fill.box.minZ())) {
                out.fill(fill);
            }
        }
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        for (TemplateBlock block : template.blocks()) {
            if (!block.air() && inColumns(area, transform.worldX(block.x(), block.z()), transform.worldZ(block.x(), block.z()))) {
                out.block(block, transform);
            }
        }
    }

    private static void write(World world, Placement p, Template template, Foundation foundation, Box area) {
        Rotation rotation = Rotations.toMinecraft(p.libraryRotation());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        writePart(p, template, foundation, area, new Writes() {
            @Override
            public void clear(Box box) {
                PlacementBuilder.clear(world, box);
            }

            @Override
            public void fill(Foundation.Fill fill) {
                PlacementBuilder.fill(world, fill, rotation);
            }

            @Override
            public void block(TemplateBlock block, TemplateTransform transform) {
                PlacementBuilder.write(world, pos, block, transform);
            }
        });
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
            if (chunk != null && PlacementBuilder.holdsContent(chunk.getTileEntity(at, net.minecraft.world.chunk.Chunk.EnumCreateEntityType.CHECK))) {
                suspend(ledger, p, null, "content before completion", "the container at marker " + m.name() + " at " + at.getX() + " " + at.getY()
                        + " " + at.getZ() + " held content before the placement was complete");
                return;
            }
        }
        ledger.setState(p, PlacementState.COMPLETED, "");
        if (!p.test()) {
            stats.completed(p.dimension(), p.id());
        }
        handoff.completed(world, ledger, p, type, template);
        completion.completed(world, ledger, p);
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

    // The change watch: player and explosion changes in the reserved space of a pending part.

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

    /** Blocks an explosion listed in the space of a pending part, with what they were, checked at the end of the tick. */
    private final List<Object[]> blasted = new java.util.ArrayList<>();

    /**
     * An explosion lists every position its blast reaches, air included, and also when it breaks
     * nothing (with mob griefing off, for example). So the blocks it lists in the space of a
     * pending part are remembered, and only those it really changed count, at the end of the tick.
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
            if (before != null && before.getMaterial() != net.minecraft.block.material.Material.AIR && inPendingSpace(ledger, at)) {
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

    private static boolean inPendingSpace(PlacementLedger ledger, BlockPos at) {
        for (Placement p : ledger.pendingPartsIn(Box.populationAreaChunk(at.getX()), Box.populationAreaChunk(at.getZ()))) {
            if (p.holdsSpace() && p.everything().contains(at.getX(), at.getY(), at.getZ())) {
                return true;
            }
        }
        return false;
    }

    /** Records a change at a position for every pending part whose population area and reserved space hold it. Reads no chunk. */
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
        for (Placement p : ledger.pendingPartsIn(cx, cz)) {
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
