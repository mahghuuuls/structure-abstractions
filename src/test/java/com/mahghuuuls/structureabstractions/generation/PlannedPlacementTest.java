package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.ChunkPos;

/** Large candidates decided once in the planned order, and the check of a part before it is written. */
class PlannedPlacementTest {

    private static final ResourceLocation HALL = new ResourceLocation("test:hall");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private final GenerationStats stats = new GenerationStats();
    private final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
        }

        @Override
        public void error(String message, Throwable cause) {
        }
    }, false);
    private final CandidatePlanner planner = new CandidatePlanner(stats, log, null, null, null, null);
    private long nextId = 1;

    /** A world stand-in: flat ground at 64 unless a chunk says otherwise; which chunks are loaded, saved, populated. */
    private static final class World implements PlanTerrain.Chunks, Terrain {
        final Map<Long, Integer> loadedGround = new HashMap<>();
        final Set<Long> oldLoaded = new HashSet<>();
        final Set<Long> populated = new HashSet<>();
        final Set<Long> saved = new HashSet<>();
        final Map<Long, ChunkSummary> previewOverride = new HashMap<>();
        final Set<Long> previewFails = new HashSet<>();
        /** When set, every chunk not loaded is in the save; every chunk is previewed this way; every preview fails. */
        boolean allSaved;
        @Nullable
        java.util.function.BiFunction<Integer, Integer, ChunkSummary> previewAll;
        boolean allFail;
        /** When set, every chunk is loaded at this ground, new and not populated (or populated with allPopulated). */
        @Nullable
        Integer allLoaded;
        boolean allPopulated;
        int previews;

        @Nullable
        @Override
        public PlanTerrain.Loaded loaded(int chunkX, int chunkZ) {
            long key = ChunkPos.asLong(chunkX, chunkZ);
            Integer ground = allLoaded != null ? allLoaded : loadedGround.get(key);
            if (ground == null) {
                return null;
            }
            return new PlanTerrain.Loaded() {
                @Override
                public boolean isNew() {
                    return !oldLoaded.contains(key);
                }

                @Override
                public boolean populated() {
                    return allPopulated || populated.contains(key);
                }

                @Override
                public IBlockState state(int localX, int y, int localZ) {
                    return y <= ground ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState();
                }

                @Override
                public int height(int localX, int localZ) {
                    return ground + 1;
                }
            };
        }

        @Override
        public boolean saved(int chunkX, int chunkZ) {
            return allSaved || allLoaded != null || saved.contains(ChunkPos.asLong(chunkX, chunkZ))
                    || loadedGround.containsKey(ChunkPos.asLong(chunkX, chunkZ));
        }

        @Override
        public TerrainPreview.Result preview(int chunkX, int chunkZ) {
            long key = ChunkPos.asLong(chunkX, chunkZ);
            if (saved(chunkX, chunkZ)) {
                return new TerrainPreview.Result(TerrainPreview.Kind.UNKNOWN_AGE, null);
            }
            if (allFail || previewFails.contains(key)) {
                return new TerrainPreview.Result(TerrainPreview.Kind.FAILED, null);
            }
            previews++;
            ChunkSummary s = previewAll != null ? previewAll.apply(chunkX, chunkZ) : previewOverride.get(key);
            return new TerrainPreview.Result(TerrainPreview.Kind.PREVIEW, s != null ? s : ChunkSummaryTest.flat(chunkX, chunkZ, 64));
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation("minecraft:plains");
        }

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.singleton("PLAINS");
        }

        // The base terrain: identity and vanilla pieces only.
        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public boolean hasSkyLight() {
            return true;
        }

        @Override
        public long seed() {
            return 99;
        }

        @Override
        public int buildHeight() {
            return 256;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area) {
            return Collections.emptyList();
        }

        PlanTerrain terrain() {
            return new PlanTerrain(this, this);
        }
    }

    /** A flat square floor of the given side at template height 0. */
    private static Template floor(int side) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < side; x++) {
            for (int z = 0; z < side; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
            }
        }
        return new Template(HALL, side, 3, side, blocks, Declarations.none());
    }

    private static StructureType hall(StructureTypeSpec.Builder spec) {
        return new StructureType(HALL, spec.template(HALL).build(), Collections.singletonList(floor(48)), EnumSet.of(Rotation.NONE),
                Collections.<String>emptyList());
    }

    private PlacementLedger ledger() {
        return new PlacementLedger(0, new PlacementLedger.IdSource() {
            @Override
            public long next() {
                return nextId++;
            }

            @Override
            public void keepAbove(long usedId) {
            }
        }, () -> { });
    }

    /** Populates the areas of a square of chunks in the given order and returns the anchors approved. */
    private Set<String> explore(StructureType type, PlacementLedger ledger, boolean reverse) {
        World world = new World();
        Set<String> anchors = new TreeSet<>();
        List<int[]> areas = new ArrayList<>();
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                areas.add(new int[] {x, z});
            }
        }
        if (reverse) {
            Collections.reverse(areas);
        }
        for (int[] a : areas) {
            for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, a[0], a[1], Collections.singletonList(type))) {
                if (o.placement != null) {
                    anchors.add(o.placement.anchorX() + " " + o.placement.anchorZ());
                }
            }
        }
        return anchors;
    }

    @Test
    void eachCandidateIsDecidedOnceWhateverTheOrder() {
        StructureType type = hall(StructureTypeSpec.builder().chance(0.3).spacing(0));
        PlacementLedger east = ledger();
        Set<String> fromWest = explore(type, east, false);
        long decided = east.decided().count();
        long candidates = stats.candidates();
        assertTrue(fromWest.size() > 1, "the fixture approves more than one hall: " + fromWest);
        assertEquals(candidates, stats.approvals() + stats.totalRejections(), "every candidate has exactly one outcome");
        assertEquals(candidates, decided, "each candidate is recorded decided once");
        PlacementLedger west = ledger();
        Set<String> fromEast = explore(type, west, true);
        assertEquals(fromWest, fromEast, "the same anchors are approved from either direction");
        for (Placement p : east.all()) {
            assertTrue(p.builtInParts());
            assertEquals(p.parts().size(), p.partsPending(), "nothing is written while deciding");
            assertTrue(p.parts().size() >= 9 && p.parts().size() <= 16, "48 by 48 meets 3 or 4 population areas each way: " + p.parts().size());
        }
    }

    @Test
    void aCandidateIsDecidedWhenTheFirstAreaItReachesPopulates() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        World world = new World();
        // Area 5 5 can be reached by the candidates of chunks 2 to 5 each way; those are decided now.
        List<CandidatePlanner.Outcome> outcomes = planner.decideIn(world.terrain(), ledger, 5, 5, Collections.singletonList(type));
        assertFalse(outcomes.isEmpty());
        for (int ox = 2; ox <= 5; ox++) {
            for (int oz = 2; oz <= 5; oz++) {
                assertEquals(true, ledger.decided().decided(HALL, ox, oz) || !reaches(type, ox, oz, 5, 5), ox + " " + oz);
            }
        }
        assertFalse(ledger.decided().decided(HALL, 20, 20), "a candidate far away waits for its own areas");
        assertTrue(planner.decideIn(world.terrain(), ledger, 5, 5, Collections.singletonList(type)).isEmpty(), "nothing is decided twice");
    }

    private static boolean reaches(StructureType type, int ox, int oz, int ax, int az) {
        java.util.Random r = new java.util.Random(CandidatePlanner.seed(99, ox, oz, type.id()));
        r.nextDouble();
        CandidatePlanner.Choice c = CandidatePlanner.Choice.drawPlanned(type, ox, oz, r);
        Box cols = c.template.view(c.rotation).extent().offset(c.anchorX, 0, c.anchorZ);
        int min = Box.populationAreaMin(ax);
        int minZ = Box.populationAreaMin(az);
        return cols.maxX() >= min && cols.minX() <= min + 15 && cols.maxZ() >= minZ && cols.minZ() <= minZ + 15;
    }

    /**
     * The first candidate a type makes at area 5 5 that is not outranked by a neighbour (the
     * approved one when there is one), decided against the given world.
     */
    private CandidatePlanner.Outcome first(StructureType type, World world, PlacementLedger ledger) {
        // The areas from 5 5 on, until one decides a candidate that no neighbour outranks.
        for (int x = 5; x < 15; x++) {
            List<CandidatePlanner.Outcome> outcomes = planner.decideIn(world.terrain(), ledger, x, 5, Collections.singletonList(type));
            for (CandidatePlanner.Outcome o : outcomes) {
                if (o.placement != null) {
                    return o;
                }
            }
            for (CandidatePlanner.Outcome o : outcomes) {
                if (!(o.reason == RejectionReason.SPACING && o.detail != null && o.detail.contains("ranks higher"))) {
                    return o;
                }
            }
        }
        throw new AssertionError("every candidate was outranked");
    }

    @Test
    void oldTerrainUnknownAgeAndPopulatedAreasAreRefused() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        World unknown = new World();
        unknown.allSaved = true;
        assertAll(type, unknown, RejectionReason.OLD_TERRAIN);
        assertEquals(0, unknown.previews, "a chunk of unknown age is never previewed or read");
        World populated = new World();
        populated.allLoaded = 64;
        populated.allPopulated = true;
        CandidatePlanner.Outcome old = first(type, populated, ledger());
        assertEquals(RejectionReason.OLD_TERRAIN, old.reason);
        assertTrue(old.detail.contains("has populated already"), old.detail);
        World fresh = new World();
        fresh.allLoaded = 64;
        assertNotNull(first(type, fresh, ledger()).placement, "loaded, new and not populated: approved, read from the loaded chunks");
        assertEquals(0, fresh.previews);
    }

    @Test
    void groundFromPreviewsRefusesLiquidUnevenAndFailedChunks() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        World flat = new World();
        CandidatePlanner.Outcome ok = first(type, flat, ledger());
        assertNotNull(ok.placement, String.valueOf(ok.reason));
        assertEquals(64, ok.placement.anchorY(), "the floor replaces the top ground block, at 64");

        // Every chunk wet in one column, stepped, or failing: every candidate is refused.
        World wet = new World();
        wet.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> x == 0 && z == 0 && y == 65 ? ChunkSummary.Kind.WATER : null);
        World stepped = new World();
        stepped.previewAll = (cx, cz) -> ChunkSummaryTest.flat(cx, cz, 64 + 7 * Math.floorMod(cx + cz, 2));
        World failing = new World();
        failing.allFail = true;
        assertAll(type, wet, RejectionReason.LIQUID);
        assertAll(type, stepped, RejectionReason.TERRAIN);
        assertAll(type, failing, RejectionReason.TERRAIN);
    }

    /** Every candidate at area 5 5 is refused for the reason, apart from those a neighbour outranks; at least one is. */
    private void assertAll(StructureType type, World world, RejectionReason expected) {
        List<CandidatePlanner.Outcome> outcomes = new ArrayList<>();
        PlacementLedger ledger = ledger();
        for (int x = 5; x < 15; x++) {
            outcomes.addAll(planner.decideIn(world.terrain(), ledger, x, 5, Collections.singletonList(type)));
        }
        int found = 0;
        for (CandidatePlanner.Outcome o : outcomes) {
            if (o.reason == RejectionReason.SPACING && o.detail != null && o.detail.contains("ranks higher")) {
                continue;
            }
            assertEquals(expected, o.reason, String.valueOf(o.detail));
            found++;
        }
        assertTrue(found > 0);
    }

    @Test
    void aReachedLimitRefusesBeforeAnyPreview() {
        StructureType unique = hall(StructureTypeSpec.builder().chance(0.3).spacing(0).occurrenceLimit(1, StructureTypeSpec.LimitScope.SAVE));
        PlacementLedger ledger = ledger();
        World world = new World();
        assertNotNull(first(unique, world, ledger).placement);
        int previews = world.previews;
        World later = new World();
        int limited = 0;
        for (int x = 30; x < 60; x++) {
            for (CandidatePlanner.Outcome o : planner.decideIn(later.terrain(), ledger, x, 30, Collections.singletonList(unique))) {
                assertTrue(o.reason == RejectionReason.LIMIT || o.reason == RejectionReason.SPACING, String.valueOf(o.reason));
                limited += o.reason == RejectionReason.LIMIT ? 1 : 0;
            }
        }
        assertTrue(limited > 0, "a candidate no neighbour outranks is refused by the limit");
        assertEquals(0, later.previews, "a limit reached costs no preview");
        assertTrue(previews > 0);
    }

    @Test
    void aSmallOrUndergroundTypeIsNotDecidedHere() {
        StructureType small = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).build(),
                Collections.singletonList(floor(9)), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        assertTrue(planner.decideIn(new World().terrain(), ledger(), 5, 5, Collections.singletonList(small)).isEmpty());
        StructureType crypt = hall(StructureTypeSpec.builder().chance(1).underground(10, 40));
        assertTrue(planner.decideIn(new World().terrain(), ledger(), 5, 5, Collections.singletonList(crypt)).isEmpty());
    }

    // The check of a part before it is written.

    /** Real ground of the part's area: flat at the given height, all new terrain unless set. */
    private static final class Ground implements Terrain {
        final int height;
        boolean liquid;
        boolean oldChunks;

        Ground(int height) {
            this.height = height;
        }

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public boolean hasSkyLight() {
            return true;
        }

        @Override
        public long seed() {
            return 99;
        }

        @Override
        public int buildHeight() {
            return 256;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            return liquid ? LIQUID : height;
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            return !oldChunks;
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            return y <= height ? y : y - limit <= height ? height : NONE;
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return y > height;
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation("minecraft:plains");
        }

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.singleton("PLAINS");
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area) {
            return Collections.emptyList();
        }
    }

    private Placement planned(StructureType type, PlacementLedger ledger) {
        CandidatePlanner.Outcome o = first(type, new World(), ledger);
        assertNotNull(o.placement);
        return o.placement;
    }

    @Test
    void thePartCheckSuspendsOnChangesAndGroundOutsideThePlan() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        Template template = type.templates().get(0);
        Part part = p.parts().get(p.parts().size() - 1);
        Box area = part.area();

        assertNull(PartBuilder.check(new Ground(64), ledger, p, part, type, template, area).reason, "the planned ground passes");
        assertTrue(PartBuilder.check(new Ground(64), ledger, p, part, type, template, area).extra.isEmpty(), "the planned ground needs no more foundation");
        PartBuilder.Check lower = PartBuilder.check(new Ground(62), ledger, p, part, type, template, area);
        assertNull(lower.reason, "2 lower is within the variation and the foundation depth");
        assertFalse(lower.extra.isEmpty(), "its foundation, not planned, is returned to be added to the reservation");
        assertNull(ledger.extendFoundation(p, lower.extra));
        assertTrue(p.terrainChangeSpace().intersects(lower.extra.bounds()), "the added foundation is reserved");
        assertTrue(PartBuilder.check(new Ground(62), ledger, p, part, type, template, area).extra.isEmpty(), "and not asked for again");
        PartBuilder.Check far = PartBuilder.check(new Ground(57), ledger, p, part, type, template, area);
        assertEquals("ground changed", far.reason);
        assertTrue(far.detail.contains("outside y 58 to 64"), "7 lower is outside the variation of 6 for a 48 wide type: " + far.detail);
        assertEquals("ground changed", PartBuilder.check(new Ground(65), ledger, p, part, type, template, area).reason, "above the floor does not");
        Ground wet = new Ground(64);
        wet.liquid = true;
        assertEquals("ground changed", PartBuilder.check(wet, ledger, p, part, type, template, area).reason);
        Ground old = new Ground(64);
        old.oldChunks = true;
        assertEquals("old terrain", PartBuilder.check(old, ledger, p, part, type, template, area).reason);

        // A foundation cell inside a recorded external envelope is refused, naming the structure.
        Box written = PartBuilder.writtenIn(p, area).bounds();
        com.mahghuuuls.structureabstractions.geometry.VolumeSet cell = com.mahghuuuls.structureabstractions.geometry.VolumeSet.of(
                Box.between(written.minX(), written.minY(), written.minZ(), written.minX(), written.minY(), written.minZ()));
        com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess.recordExternal(ledger, "rc", "well", Box.between(written.minX(), written.minY(), written.minZ(), written.minX(), written.maxY(), written.minZ()),
                java.util.Collections.<Box>emptyList());
        assertEquals("the external structure rc well", ledger.extendFoundation(p, cell));
        PartBuilder.Check overExternal = PartBuilder.check(new Ground(64), ledger, p, part, type, template, area);
        assertEquals("world changed", overExternal.reason, "the part would write into the structure recorded while it was pending");
        assertEquals("the external structure rc well was recorded in its space while the part was pending", overExternal.detail);
        assertNull(PartBuilder.check(new Ground(64), ledger, p, p.parts().get(0), type, template, p.parts().get(0).area()).reason,
                "another part of the hall would not");
        assertTrue(PartBuilder.writtenIn(p, area).bounds().minX() >= area.minX() && PartBuilder.writtenIn(p, area).bounds().maxX() <= area.maxX(),
                "only what lies in the area's columns");

        assertTrue(ledger.recordPartChange(p, part, "a player placed minecraft:cobblestone at 1 2 3"));
        assertEquals("world changed", PartBuilder.check(new Ground(64), ledger, p, part, type, template, area).reason);
        assertFalse(ledger.recordPartChange(p, part, "a second change"), "the first change is kept");
        assertEquals(PartState.PENDING, part.state(), "the check itself records nothing");
    }

    @Test
    void aLargeTestPlacementMeetsARecordedEnvelopeBeforeItsGroundIsRead() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Ground wet = new Ground(64);
        wet.liquid = true;
        assertEquals(RejectionReason.LIQUID, planner.evaluateTest(wet, ledger, type, 0, 0, Rotation.NONE).reason, "control: the ground refuses it");
        // The hall's columns are x and z 0 to 47; the envelope keeps 2 empty columns from its far corner, at a height it never reaches.
        com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess.recordExternal(ledger, "castle", "castle@3,3",
                Box.between(50, 5, 50, 70, 20, 70), java.util.Collections.<Box>emptyList());
        assertEquals(RejectionReason.EXTERNAL, planner.evaluateTest(wet, ledger, type, 0, 0, Rotation.NONE).reason,
                "the recorded envelope is met at any height, before the ground");
        assertEquals(RejectionReason.LIQUID, planner.evaluateTest(wet, ledger, type, -2, -2, Rotation.NONE).reason,
                "4 empty columns away it is the ground again");
    }

    @Test
    void cornerChunksAreReadFirst() {
        List<int[]> order = CandidatePlanner.cornersFirst(Box.between(0, 0, 0, 47, 0, 47));
        assertEquals(9, order.size());
        assertEquals("0 0", order.get(0)[0] + " " + order.get(0)[1]);
        assertEquals("2 2", order.get(1)[0] + " " + order.get(1)[1]);
        assertEquals("2 0", order.get(2)[0] + " " + order.get(2)[1]);
        assertEquals("0 2", order.get(3)[0] + " " + order.get(3)[1]);
        assertEquals(1, CandidatePlanner.cornersFirst(Box.between(1, 0, 1, 5, 0, 5)).size());
    }

    @Test
    void ofTwoConflictingCandidatesOnlyTheHigherRankedMayBeApproved() {
        // Spacing 32: candidates of chunks a few chunks apart conflict; the result is the same in either order.
        StructureType type = hall(StructureTypeSpec.builder().chance(0.4).spacing(32));
        PlacementLedger forward = ledger();
        Set<String> a = explore(type, forward, false);
        Set<String> b = explore(type, ledger(), true);
        assertEquals(a, b, "the same anchors from either direction");
        assertTrue(stats.rejections(RejectionReason.SPACING) > 0, "some candidates are outranked");
        List<Placement> halls = new ArrayList<>(forward.all());
        for (int i = 0; i < halls.size(); i++) {
            for (int j = i + 1; j < halls.size(); j++) {
                assertTrue(halls.get(i).structureSpace().horizontalGap(halls.get(j).structureSpace()) >= 32, "approved halls keep the spacing");
            }
        }
    }

    @Test
    void aHigherRankedRivalThatCannotStandThereRejectsNothing() {
        StructureType type = hall(StructureTypeSpec.builder().chance(0.4).spacing(32));
        PlacementLedger first = ledger();
        Set<String> flat = explore(type, first, false);
        boolean freed = false;
        for (Placement h : first.all()) {
            // The same world, but the ground under this hall is uneven: it fails its site checks.
            World world = new World();
            int x0 = h.anchorX() >> 4;
            int x1 = (h.anchorX() + 47) >> 4;
            int z0 = h.anchorZ() >> 4;
            int z1 = (h.anchorZ() + 47) >> 4;
            world.previewAll = (cx, cz) -> cx >= x0 && cx <= x1 && cz >= z0 && cz <= z1
                    ? ChunkSummaryTest.flat(cx, cz, 64 + 7 * Math.floorMod(cx + cz, 2)) : ChunkSummaryTest.flat(cx, cz, 64);
            Set<String> anchors = new TreeSet<>();
            PlacementLedger ledger = ledger();
            for (int x = 0; x < 12; x++) {
                for (int z = 0; z < 12; z++) {
                    for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, x, z, Collections.singletonList(type))) {
                        if (o.placement != null) {
                            anchors.add(o.placement.anchorX() + " " + o.placement.anchorZ());
                        }
                    }
                }
            }
            anchors.removeAll(flat);
            freed |= !anchors.isEmpty();
        }
        assertTrue(freed, "a candidate that the hall outranked is approved once the hall cannot stand there");
    }

    @Test
    void theOutrankedCandidateNamesTheOneAboveIt() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(32));
        boolean named = false;
        for (CandidatePlanner.Outcome o : planner.decideIn(new World().terrain(), ledger(), 5, 5, Collections.singletonList(type))) {
            if (o.reason == RejectionReason.SPACING && o.detail != null) {
                named |= o.detail.contains("ranks higher, could stand there and is too close");
            }
        }
        assertTrue(named);
    }

    @Test
    void thePopulatingAreaItselfMayBePopulatedAlready() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        World world = new World();
        world.allLoaded = 64;
        PlacementLedger ledger = ledger();
        // As in the game, each populating chunk is marked populated before the library runs.
        boolean approved = false;
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                world.populated.add(ChunkPos.asLong(x, z));
                for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, x, z, Collections.singletonList(type))) {
                    approved |= o.placement != null;
                }
            }
        }
        assertTrue(approved, "the populating area does not count as populated already");
    }

    @Test
    void thePartsWriteEveryTemplateBlockOnceAndOnlyInsideTheirAreas() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        // The same floor with a clear space over it and a foundation stretch under every column.
        List<TemplateBlock> blocks = new ArrayList<>(type.templates().get(0).blocks());
        Template template = new Template(HALL, 48, 3, 48, blocks, new Declarations(0, com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty(),
                Collections.emptyList(), Collections.emptyList(),
                com.mahghuuuls.structureabstractions.geometry.VolumeSet.of(Box.between(0, 1, 0, 47, 2, 47)),
                com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty(), com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty()));
        List<Foundation.Fill> fills = new ArrayList<>();
        for (TemplateBlock b : blocks) {
            int x = p.anchorX() + b.x();
            int z = p.anchorZ() + b.z();
            fills.add(new Foundation.Fill(Box.between(x, p.anchorY() - 3, z, x, p.anchorY() - 1, z), b));
        }
        Foundation foundation = new Foundation(fills);
        Map<String, Integer> written = new HashMap<>();
        Map<String, Integer> filled = new HashMap<>();
        Map<String, Integer> cleared = new HashMap<>();
        for (Part part : p.parts()) {
            Box area = part.area();
            PartBuilder.writePart(p, template, foundation, area, new PartBuilder.Writes() {
                @Override
                public void clear(Box box) {
                    assertTrue(PartBuilder.clip(box, area).equals(box), "a cleared box lies inside its area: " + box);
                    for (int x = box.minX(); x <= box.maxX(); x++) {
                        for (int z = box.minZ(); z <= box.maxZ(); z++) {
                            cleared.merge(x + " " + z, 1, Integer::sum);
                        }
                    }
                }

                @Override
                public void fill(Foundation.Fill fill) {
                    assertTrue(fill.box.minX() >= area.minX() && fill.box.minX() <= area.maxX() && fill.box.minZ() >= area.minZ()
                            && fill.box.minZ() <= area.maxZ(), "a foundation stretch lies inside its area");
                    filled.merge(fill.box.minX() + " " + fill.box.minZ(), 1, Integer::sum);
                }

                @Override
                public void block(TemplateBlock block, com.mahghuuuls.structureabstractions.geometry.TemplateTransform t) {
                    int x = t.worldX(block.x(), block.z());
                    int z = t.worldZ(block.x(), block.z());
                    assertTrue(x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ(), "a block lies inside its area");
                    written.merge(x + " " + t.worldY(block.y()) + " " + z, 1, Integer::sum);
                }
            });
        }
        assertEquals(48 * 48, written.size(), "every template block is written");
        assertTrue(written.values().stream().allMatch(n -> n == 1), "and each once");
        assertEquals(48 * 48, filled.size(), "every foundation stretch is filled");
        assertTrue(filled.values().stream().allMatch(n -> n == 1), "and each once");
        assertEquals(48 * 48, cleared.size(), "every cleared column is cleared");
        assertTrue(cleared.values().stream().allMatch(n -> n == 1), "and each once");
    }

    @Test
    void aPlacementKeepsTheSettingsItWasApprovedWith() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        assertEquals(6, p.planGroundVariation());
        assertEquals(8, p.planFoundationDepth());
        Template template = type.templates().get(0);
        Part part = p.parts().get(0);
        // The author tightens the type afterwards: the pending part is still checked with the approved settings.
        StructureType stricter = hall(StructureTypeSpec.builder().chance(1).spacing(0).maxGroundVariation(0).foundationDepth(0));
        assertNull(PartBuilder.check(new Ground(62), ledger, p, part, stricter, template, part.area()).reason);
    }

    @Test
    void aBoxIsClippedToTheAreasColumns() {
        Box area = Box.between(8, 0, 8, 23, 255, 23);
        assertEquals(Box.between(8, 60, 10, 20, 70, 23), PartBuilder.clip(Box.between(0, 60, 10, 20, 70, 40), area));
        assertNull(PartBuilder.clip(Box.between(24, 60, 10, 30, 70, 20), area));
    }
}
