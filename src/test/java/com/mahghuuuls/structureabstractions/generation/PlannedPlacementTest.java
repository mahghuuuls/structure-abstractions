package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/** Large candidates decided once in the planned order, and the check of a part before it is written. */
class PlannedPlacementTest {

    private static final ResourceLocation HALL = new ResourceLocation("test:hall");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private final GenerationStats stats = new GenerationStats();
    final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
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
    private final CandidatePlanner planner = new CandidatePlanner(stats, log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
    private long nextId = 1;

    interface BlockAt {
        IBlockState at(int x, int y, int z);
    }

    /** A world stand-in: flat ground at 64 unless a chunk says otherwise; which chunks are loaded, saved, populated. */
    static final class World implements PlanTerrain.Chunks, Terrain {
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
        /** When set, the block of every place, for loaded and previewed chunks alike. */
        @Nullable
        BlockAt blocks;
        int previews;
        final List<VanillaStructureIndex.Piece> pieces = new ArrayList<>();
        /** The world spawn point, far away unless a test moves it; null while the game searches for it. */
        @Nullable
        int[] spawn = {100000, 100000};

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
                    if (blocks != null) {
                        return blocks.at((chunkX << 4) + localX, y, (chunkZ << 4) + localZ);
                    }
                    return y <= ground ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState();
                }

                @Override
                public int height(int localX, int localZ) {
                    return ground + 1;
                }

                @Override
                public int top() {
                    return 255;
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
            if (blocks != null) {
                return new TerrainPreview.Result(TerrainPreview.Kind.PREVIEW, ChunkSummaryTest.chunk(chunkX, chunkZ, 64,
                        (x, y, z) -> BlockKinds.of(blocks.at((chunkX << 4) + x, y, (chunkZ << 4) + z))));
            }
            ChunkSummary s = previewAll != null ? previewAll.apply(chunkX, chunkZ) : previewOverride.get(key);
            return new TerrainPreview.Result(TerrainPreview.Kind.PREVIEW, s != null ? s : ChunkSummaryTest.flat(chunkX, chunkZ, 64));
        }

        @Override
        public TerrainPreview.Result outline(int chunkX, int chunkZ) {
            TerrainPreview.Result full = preview(chunkX, chunkZ);
            return full.summary == null ? full : new TerrainPreview.Result(full.kind, null, full.summary.outline());
        }

        @Override
        public int highestSurface(int x, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int seaSurface() {
            return 62;
        }

        @Override
        public int waterDepth(int x, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String surfaceReadable(int chunkX, int chunkZ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation("minecraft:plains");
        }

        java.util.function.BiFunction<Integer, Integer, String> kind = (x, z) -> "PLAINS";

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.singleton(kind.apply(x, z));
        }

        boolean roofed;
        final java.util.List<net.minecraft.util.math.ChunkPos> populating = new java.util.ArrayList<>();

        // The base terrain: identity and vanilla pieces only.
        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public String dimensionType() {
            return "overworld";
        }

        @Override
        public boolean roofed() {
            return roofed;
        }

        @Override
        public int usableHeight() {
            return 256;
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
        public OpenSpace.Cell cell(int x, int y, int z) {
            return OpenSpace.Cell.of(undergroundKind(x, y, z), true);
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String readable(int chunkX, int chunkZ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<net.minecraft.util.math.ChunkPos> populating() {
            return populating;
        }

        @Override
        public boolean decorationRunning() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int[] spawn() {
            return spawn;
        }

        @Override
        public String knowStarts(Box columns) {
            return null;
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, java.util.function.Function<VanillaStructureIndex.Piece, Box> form) {
            List<VanillaStructureIndex.Piece> near = new ArrayList<>();
            for (VanillaStructureIndex.Piece piece : pieces) {
                if (form.apply(piece) != null && form.apply(piece).intersects(area)) {
                    near.add(piece);
                }
            }
            return near;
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
        return new Template(HALL, side, 3, side, TemplateBlocks.of(blocks), Declarations.none());
    }

    static StructureType hall(StructureTypeSpec.Builder spec) {
        return new StructureType(HALL, spec.template(HALL).build(), Collections.singletonList(floor(48)), EnumSet.of(Rotation.NONE),
                Collections.<String>emptyList());
    }

    PlacementLedger ledger() {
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
    void eachColumnIsReadFromItsOwnChunk() {
        World world = new World();
        // Two loaded chunks and two previews, side by side in both directions, each with its own ground.
        int[][] ground = {{70, 40}, {55, 90}};
        world.loadedGround.put(ChunkPos.asLong(0, 0), ground[0][0]);
        world.loadedGround.put(ChunkPos.asLong(1, 1), ground[1][1]);
        world.previewOverride.put(ChunkPos.asLong(0, 1), ChunkSummaryTest.flat(0, 1, ground[0][1]));
        world.previewOverride.put(ChunkPos.asLong(1, 0), ChunkSummaryTest.flat(1, 0, ground[1][0]));
        PlanTerrain terrain = world.terrain();
        for (int c = 0; c < 4; c++) {
            assertNull(terrain.readable(c & 1, c >> 1));
        }
        // Row by row in each direction, so the next column lies in another chunk along x and along z.
        for (int n = 0; n < 32; n++) {
            int x = 14 + (n < 16 ? n >> 2 : n & 3);
            int z = 14 + (n < 16 ? n & 3 : n >> 2 & 3);
            int top = ground[x >> 4][z >> 4];
            assertEquals(top, terrain.groundHeight(x, z, false), x + " " + z);
            assertEquals(ChunkSummary.Kind.SOLID, terrain.undergroundKind(x, top, z), x + " " + z);
            assertEquals(ChunkSummary.Kind.OPEN, terrain.undergroundKind(x, top + 1, z), x + " " + z);
            assertTrue(terrain.isAir(x, top + 1, z) && !terrain.isAir(x, top, z), x + " " + z);
        }
        // A chunk that was generated since is read as it is now, once it is made readable again.
        assertEquals(55, terrain.groundHeight(16, 0, false));
        world.loadedGround.put(ChunkPos.asLong(1, 0), 61);
        assertNull(terrain.readable(1, 0));
        assertEquals(61, terrain.groundHeight(16, 0, false));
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
        CandidatePlanner.Choice c = CandidatePlanner.Choice.drawPlanned(SiteMode.of(type, SiteModeTest.OPEN), type, ox, oz, r, null);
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
    void belowARoofNothingIsReservedBesideAChunkThatIsStillBeingPopulated() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        World far = new World();
        far.roofed = true;
        far.populating.add(new ChunkPos(50, 50));
        assertNotNull(first(type, far, ledger()).placement, "control: a chunk that cannot reach it");
        World open = new World();
        World near = new World();
        near.roofed = true;
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                near.populating.add(new ChunkPos(x, z));
                open.populating.add(new ChunkPos(x, z));
            }
        }
        assertNotNull(first(type, open, ledger()).placement, "below open sky the choices stay as they were");
        CandidatePlanner.Outcome refused = first(type, near, ledger());
        assertEquals(RejectionReason.OLD_TERRAIN, refused.reason);
        assertTrue(refused.detail.contains("is still being populated"), refused.detail);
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
    void aSmallSurfaceTypeIsNotDecidedHere() {
        StructureType small = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).build(),
                Collections.singletonList(floor(9)), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        assertTrue(planner.decideIn(new World().terrain(), ledger(), 5, 5, Collections.singletonList(small)).isEmpty());
    }

    // Underground candidates.

    private static final ResourceLocation CRYPT = new ResourceLocation("test:crypt");

    /** A crypt of the given side, 8 blocks high, as one structure-space box. */
    private static StructureType crypt(int side, StructureTypeSpec.Builder spec) {
        return crypt(CRYPT, side, spec);
    }

    /** A crypt type of the given id and side, 8 blocks high, as one structure-space box. */
    private static StructureType crypt(ResourceLocation id, int side, StructureTypeSpec.Builder spec) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < side; x++) {
            for (int z = 0; z < side; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
                blocks.add(new TemplateBlock(x, 7, z, Blocks.STONEBRICK.getDefaultState(), null, false));
            }
        }
        Template t = new Template(id, side, 8, side, TemplateBlocks.of(blocks), Declarations.none());
        return new StructureType(id, spec.template(id).build(), Collections.singletonList(t), EnumSet.of(Rotation.NONE),
                Collections.<String>emptyList());
    }

    /** Explores a square of areas in the given order against the world and returns the approved placements. */
    private List<Placement> exploreUnderground(StructureType type, World world, PlacementLedger ledger, boolean reverse) {
        return exploreUnderground(Collections.singletonList(type), world, ledger, reverse, false);
    }

    /**
     * Explores a square of areas in the given order and returns the approved placements; with
     * {@code populate}, each area is then loaded and marked populated, as the world does, and
     * no placement may have a part in an area that has populated before it was approved (that
     * part would never be built).
     */
    private List<Placement> exploreUnderground(List<StructureType> types, World world, PlacementLedger ledger, boolean reverse,
                                               boolean populate) {
        List<int[]> areas = new ArrayList<>();
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                areas.add(new int[] {x, z});
            }
        }
        if (reverse) {
            Collections.reverse(areas);
        }
        List<Placement> approved = new ArrayList<>();
        for (int[] a : areas) {
            for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, a[0], a[1], types)) {
                if (o.placement != null) {
                    approved.add(o.placement);
                    for (Part part : o.placement.parts()) {
                        int ax = Box.populationAreaChunk(part.area().minX());
                        int az = Box.populationAreaChunk(part.area().minZ());
                        assertFalse(populate && world.populated.contains(ChunkPos.asLong(ax, az)),
                                "placement at " + o.placement.anchorX() + " " + o.placement.anchorZ()
                                        + " has a part in the populated area " + ax + " " + az);
                    }
                }
            }
            if (populate) {
                for (int dx = 0; dx <= 1; dx++) {
                    for (int dz = 0; dz <= 1; dz++) {
                        world.loadedGround.put(ChunkPos.asLong(a[0] + dx, a[1] + dz), 64);
                    }
                }
                world.populated.add(ChunkPos.asLong(a[0], a[1]));
            }
        }
        return approved;
    }

    @Test
    void anUndergroundCandidateIsDecidedWhereItsShellFirstMeetsAPopulatingArea() {
        // With the areas populated as they are explored, a crypt whose shell lies in the area west
        // or north of its space is decided when that area populates, so both directions agree.
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(0.5).spacing(0).underground(10, 40));
        List<Placement> forward = exploreUnderground(Collections.singletonList(type), new World(), ledger(), false, true);
        Set<String> anchors = new TreeSet<>();
        int edge = 0;
        for (Placement p : forward) {
            anchors.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
            if (Math.floorMod(p.anchorX() - 8, 16) == 0 || Math.floorMod(p.anchorZ() - 8, 16) == 0) {
                edge++;
            }
        }
        assertTrue(edge > 0, "the fixture has a crypt whose shell lies in the area west or north of its space: " + anchors);
        Set<String> backward = new TreeSet<>();
        for (Placement p : exploreUnderground(Collections.singletonList(type), new World(), ledger(), true, true)) {
            backward.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertEquals(anchors, backward, "the same crypts from either direction");
    }

    @Test
    void anOldChunkUnderTheShellAloneRefusesTheCandidate() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        // A crypt whose space starts on a chunk's west or north edge ends on its east or south edge, and has its shell of 1 in
        // the chunk east or south of it. That chunk's population area is not one the crypt writes in, so only the age check of
        // the shell's columns can see it.
        Placement edge = null;
        for (Placement p : exploreUnderground(type, new World(), ledger(), false)) {
            if (edge == null && (Math.floorMod(p.anchorX(), 16) == 0 || Math.floorMod(p.anchorZ(), 16) == 0)) {
                edge = p;
            }
        }
        assertNotNull(edge, "the fixture has a crypt on a chunk's west or north edge");
        boolean east = Math.floorMod(edge.anchorX(), 16) == 0;
        int shellChunk = ((east ? edge.anchorX() : edge.anchorZ()) >> 4) + 1;
        // That row of chunks is loaded, solid, and old: only the shell lies over it.
        World world = new World();
        for (int c = -2; c < 14; c++) {
            long key = east ? ChunkPos.asLong(shellChunk, c) : ChunkPos.asLong(c, shellChunk);
            world.loadedGround.put(key, 64);
            world.oldLoaded.add(key);
        }
        String refused = null;
        PlacementLedger ledger = ledger();
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, x, z, Collections.singletonList(type))) {
                    assertFalse(o.placement != null && o.placement.anchorX() == edge.anchorX() && o.placement.anchorZ() == edge.anchorZ(),
                            "the crypt over the old chunk is not approved");
                    if (o.reason == RejectionReason.OLD_TERRAIN && o.detail != null && o.detail.matches(east
                            ? "chunk " + shellChunk + " -?\\d+ is old.*" : "chunk -?\\d+ " + shellChunk + " is old.*")) {
                        refused = o.detail;
                    }
                }
            }
        }
        assertNotNull(refused, "a candidate is refused for the old chunk under its shell");
    }

    @Test
    void anUndergroundAndASurfaceTypeWhoseGroupsShareColumnsAreNotRivals() {
        StructureType hall = hall(StructureTypeSpec.builder().chance(1).spacing(0).spacingGroup("halls").shareColumnsWith("crypts"));
        StructureType crypt = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40).spacingGroup("crypts")
                .shareColumnsWith("halls"));
        List<Placement> approved = exploreUnderground(java.util.Arrays.asList(hall, crypt), new World(), ledger(), false, true);
        boolean stacked = false;
        for (Placement a : approved) {
            for (Placement b : approved) {
                stacked |= a.structureType().equals(HALL) && b.structureType().equals(CRYPT) && a.structureSpace().sharesColumnsWith(b.structureSpace());
            }
        }
        assertTrue(stacked, "a crypt is approved under a hall: " + approved.size() + " approved");
    }

    @Test
    void twoCandidatesOverCommonColumnsAtHeightsThatDoNotMeetAreBothApproved() {
        // Spacing 0: the ledger lets two crypts stand one above the other when their spaces,
        // shells and covers do not meet, so the planner judges them at the heights it found.
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        List<Placement> forward = exploreUnderground(Collections.singletonList(type), new World(), ledger(), false, true);
        Set<String> anchors = new TreeSet<>();
        boolean stacked = false;
        for (Placement a : forward) {
            anchors.add(a.anchorX() + " " + a.anchorY() + " " + a.anchorZ());
            for (Placement b : forward) {
                stacked |= a != b && a.structureSpace().sharesColumnsWith(b.structureSpace());
            }
        }
        assertTrue(stacked, "two crypts over common columns are both approved: " + anchors);
        Set<String> backward = new TreeSet<>();
        for (Placement p : exploreUnderground(Collections.singletonList(type), new World(), ledger(), true, true)) {
            backward.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertEquals(anchors, backward, "the same crypts from either direction");
    }

    @Test
    void aRivalWithAWideShellIsFoundAndKeptApart() {
        // A crypt with a shell of 30 keeps rock far past its own columns: a candidate of another
        // type whose space would lie in that rock is its rival, whichever is decided first.
        ResourceLocation wide = new ResourceLocation("test:crypt_wide");
        List<StructureType> types = java.util.Arrays.asList(
                crypt(16, StructureTypeSpec.builder().chance(0.5).spacing(0).underground(10, 40)),
                crypt(wide, 16, StructureTypeSpec.builder().chance(0.2).spacing(0).underground(10, 40).undergroundShell(30)));
        Set<String> anchors = new TreeSet<>();
        List<Placement> forward = exploreUnderground(types, new World(), ledger(), false, true);
        for (Placement p : forward) {
            anchors.add(p.structureType() + " " + p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertTrue(anchors.stream().anyMatch(a -> a.startsWith(wide.toString())), "the fixture approves a wide crypt: " + anchors);
        Set<String> backward = new TreeSet<>();
        for (Placement p : exploreUnderground(types, new World(), ledger(), true, true)) {
            backward.add(p.structureType() + " " + p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertEquals(anchors, backward, "the same crypts from either direction");
    }

    @Test
    void twoCandidatesWhoseGroupsMayStackAreRivalsWhenTheyMeetAtTheirHeights() {
        // The groups let them share columns, but where they meet at the heights found, only the
        // higher-ranked may stand, whichever is decided first.
        ResourceLocation other = new ResourceLocation("test:crypt_b");
        List<StructureType> types = java.util.Arrays.asList(
                crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40).spacingGroup("a").shareColumnsWith("b")),
                crypt(other, 16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40).spacingGroup("b").shareColumnsWith("a")));
        Set<String> anchors = new TreeSet<>();
        for (Placement p : exploreUnderground(types, new World(), ledger(), false, true)) {
            anchors.add(p.structureType() + " " + p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        Set<String> backward = new TreeSet<>();
        for (Placement p : exploreUnderground(types, new World(), ledger(), true, true)) {
            backward.add(p.structureType() + " " + p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertTrue(stats.rejections(RejectionReason.SPACING) > 0, "some candidates are outranked");
        assertEquals(anchors, backward, "the same crypts from either direction");
    }

    @Test
    void anUndergroundPartChecksTheShellWhereTheShellAloneMeetsItsArea() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        Template template = type.templates().get(0);
        // The space at x and z 24 to 39 fills the area of chunk 1; its shell of 1 at x 23 lies in the area of chunk 0.
        Candidate c = new Candidate(CRYPT, CRYPT, 0, 24, 20, 24, Rotation.NONE, VolumeSet.of(Box.ofSize(24, 20, 24, 16, 8, 16)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                OccurrenceLimit.UNLIMITED).inParts().underground(1, 4);
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(c).placement();
        Part west = null;
        for (Part part : p.parts()) {
            if (part.area().maxX() == 23 && part.area().minZ() == 24) {
                west = part;
            }
        }
        assertNotNull(west, "a part for the area that only the shell meets");
        assertNull(PartBuilder.check(new Ground(64), ledger, p, west, type, template, west.area()).reason, "solid rock passes");
        Ground hole = new Ground(64);
        hole.cave = new int[] {23, 25, 30};
        assertEquals("ground changed", PartBuilder.check(hole, ledger, p, west, type, template, west.area()).reason,
                "a hole in the shell where only the shell lies");
    }

    @Test
    void anUndergroundRequestIsRefusedBelowLandAPlayerHasSeenAndOverABlockWithSavedData() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        Placement p = planner.evaluateRequest(new Ground(64), CandidatePlannerTest.LAND, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE, "a").placement;
        assertNotNull(p, "control");
        assertEquals(new BlockPos(15, p.anchorY() + 7, 15), p.request().highestCorner());
        assertEquals(RejectionReason.VISITED, planner.evaluateRequest(new Ground(64), CandidatePlannerTest.land(Collections.singleton(CandidatePlannerTest.FakeTerrain.key(0, 0)), null),
                LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE, "a").reason);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        assertEquals(RejectionReason.OCCUPIED, planner.evaluateRequest(new Ground(64), CandidatePlannerTest.land(Collections.<Long>emptySet(),
                new int[] {p.anchorX(), p.anchorY(), p.anchorZ()}), ledger, type, 0, 0, Rotation.NONE, "a").reason, "the same height is chosen again");
        assertEquals(0, ledger.all().size());
        // Old terrain is asked first, then visited land, then the heights.
        RequestedLand seen = CandidatePlannerTest.land(Collections.singleton(CandidatePlannerTest.FakeTerrain.key(0, 0)), null);
        Ground old = new Ground(64);
        old.oldChunks = true;
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluateRequest(old, seen, ledger, type, 0, 0, Rotation.NONE, "a").reason);
        Ground low = new Ground(5);
        assertEquals(RejectionReason.CAVE, planner.evaluateRequest(low, CandidatePlannerTest.LAND, ledger, type, 0, 0, Rotation.NONE, "a").reason, "no height holds");
        assertEquals(RejectionReason.VISITED, planner.evaluateRequest(low, seen, ledger, type, 0, 0, Rotation.NONE, "a").reason);
    }

    @Test
    void anUndergroundCandidateTakesAHeightInItsRangeAndIsNeverMovedSideways() {
        StructureType type = crypt(32, StructureTypeSpec.builder().chance(0.4).spacing(0).underground(10, 40));
        PlacementLedger east = ledger();
        List<Placement> fromWest = exploreUnderground(type, new World(), east, false);
        assertTrue(fromWest.size() > 1, "the fixture approves more than one crypt: " + fromWest.size());
        Set<String> anchors = new TreeSet<>();
        Set<Integer> heights = new TreeSet<>();
        for (Placement p : fromWest) {
            assertEquals(StructureTypeSpec.PlacementMode.UNDERGROUND, p.mode());
            assertTrue(p.builtInParts());
            assertTrue(p.anchorY() >= 10 && p.anchorY() + 7 <= 40, "the whole crypt lies in y 10 to 40: " + p.anchorY());
            assertTrue(p.foundation().isEmpty(), "no foundation underground");
            anchors.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
            heights.add(p.anchorY());
        }
        assertTrue(heights.size() > 1, "the seeded start varies the height: " + heights);
        Set<String> fromEast = new TreeSet<>();
        for (Placement p : exploreUnderground(type, new World(), ledger(), true)) {
            fromEast.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertEquals(anchors, fromEast, "the same anchors and heights from either direction");
        // Every column under the cover holds at y 41 to 64 in the flat world, so a cave below 40 everywhere moves nothing sideways.
        World caves = new World();
        caves.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> y >= 5 && y <= 45 ? ChunkSummary.Kind.OPEN : null);
        PlacementLedger none = ledger();
        assertTrue(exploreUnderground(type, caves, none, false).isEmpty(), "no height of the range holds, and no other spot is tried");
        assertTrue(stats.rejections(RejectionReason.CAVE) > 0);
        // A cave in the candidate's own columns only, with solid rock all around: it is refused, not moved to the rock beside.
        StructureType small = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        // The first area from 5 5 east whose candidate is approved on solid rock.
        int areaX = 5;
        Placement onRock = null;
        for (; areaX < 15 && onRock == null; areaX++) {
            onRock = planner.decideIn(new World().terrain(), ledger(), areaX, 5, Collections.singletonList(small)).get(0).placement;
        }
        final int area = areaX - 1;
        final Placement rock = onRock;
        assertNotNull(rock, "a candidate is approved on solid rock");
        Box own = rock.structureSpace().bounds();
        World hollow = new World();
        // The function is given block positions inside the chunk.
        hollow.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> cx * 16 + x >= own.minX() && cx * 16 + x <= own.maxX()
                && cz * 16 + z >= own.minZ() && cz * 16 + z <= own.maxZ() && y >= 5 && y <= 45 ? ChunkSummary.Kind.OPEN : null);
        CandidatePlanner.Outcome refused = planner.decideIn(hollow.terrain(), ledger(), area, 5, Collections.singletonList(small)).get(0);
        assertNull(refused.placement, () -> "the same candidate over its own cave: " + own + " at y " + rock.anchorY() + ", area " + area
                + "; got " + refused.placement.structureSpace().bounds() + " at y " + refused.placement.anchorY());
        assertEquals(RejectionReason.CAVE, refused.reason, refused.detail);
    }

    @Test
    void anUndergroundCandidateSkipsTheHeightsThatDoNotHold() {
        // The order of the search is UndergroundFitTest's; here the planner must use it, not its start height alone.
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        World world = new World();
        // Open from y 10 to 30 everywhere: the lowest height that keeps the shell clear is y 32 (shell at 31).
        world.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> y >= 10 && y <= 30 ? ChunkSummary.Kind.OPEN : null);
        Placement p = first(type, world, ledger()).placement;
        assertNotNull(p);
        assertTrue(p.anchorY() >= 32 && p.anchorY() <= 33, "y 32 or 33, the only heights above the open band: " + p.anchorY());
    }

    @Test
    void liquidAtTheStartHeightGivesLiquid() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 20));
        World world = new World();
        world.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> x == 4 && z == 4 ? ChunkSummary.Kind.LAVA : null);
        CandidatePlanner.Outcome o = planner.decideIn(world.terrain(), ledger(), 5, 5, Collections.singletonList(type)).get(0);
        assertEquals(RejectionReason.LIQUID, o.reason, o.detail);
        assertTrue(o.detail.contains("is lava"), o.detail);
    }

    @Test
    void villagePiecesCountForUndergroundCandidatesDownToTheirGap() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 20));
        Box everywhere = Box.between(-100, 60, -100, 400, 70, 400);
        Box counted = VanillaStructureIndex.counted("Village", "ViBH", everywhere, 255);
        // A built house over every candidate: more than 20 blocks above the crypts, which reach y 24 with their cover.
        World over = new World();
        over.pieces.add(new VanillaStructureIndex.Piece("Village", "ViBH", everywhere, counted,
                VanillaStructureIndex.below("Village", "ViBH", everywhere, 61, counted, VanillaStructureIndex.Levels.DEFAULT), counted));
        assertNotNull(first(type, over, ledger()).placement, "a crypt well below a village is allowed");
        // A deep piece of another kind counts as saved.
        World deep = new World();
        Box shaft = Box.between(-100, 5, -100, 400, 40, 400);
        deep.pieces.add(new VanillaStructureIndex.Piece("Mineshaft", "MSCorridor", shaft, shaft));
        CandidatePlanner.Outcome o = planner.decideIn(deep.terrain(), ledger(), 5, 5, Collections.singletonList(type)).get(0);
        assertEquals(RejectionReason.VANILLA, o.reason);
        assertTrue(o.detail.contains("Mineshaft"), o.detail);
        // The same village seen by a surface hall counts at every height.
        assertEquals(RejectionReason.VANILLA, planner.decideIn(over.terrain(), ledger(), 5, 5,
                Collections.singletonList(hall(StructureTypeSpec.builder().chance(1).spacing(0)))).get(0).reason);
    }

    @Test
    void aTemplePieceMetAtEveryHeightOfTheRangeRefusesBeforeTheGround() {
        // A desert temple over every candidate: its hidden chamber with the gap reaches down to y 42.
        Box temple = Box.between(-100, 64, -100, 400, 78, 400);
        Box counted = VanillaStructureIndex.counted("Temple", "TeDP", temple, 255);
        Box below = VanillaStructureIndex.below("Temple", "TeDP", temple, 0, counted, VanillaStructureIndex.Levels.DEFAULT);
        assertEquals(42, below.minY());
        // Open ground everywhere in the range, so the ground alone would refuse with "cave".
        World caves = new World();
        caves.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 64, (x, y, z) -> y >= 5 && y <= 60 ? ChunkSummary.Kind.OPEN : null);
        caves.pieces.add(new VanillaStructureIndex.Piece("Temple", "TeDP", temple, counted, below, counted));
        // y 38 to 45 for an 8 high crypt: its only height 38, its cover up to y 49, meets the chamber's gap at every height.
        StructureType near = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(38, 45));
        CandidatePlanner.Outcome o = planner.decideIn(caves.terrain(), ledger(), 5, 5, Collections.singletonList(near)).get(0);
        assertEquals(RejectionReason.VANILLA, o.reason, o.detail);
        assertTrue(o.detail.contains("TeDP"), o.detail);
        // y 10 to 40: its lowest heights keep below y 42 with their cover, so the temple cannot refuse it before the ground.
        StructureType deep = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        assertEquals(RejectionReason.CAVE, planner.decideIn(caves.terrain(), ledger(), 5, 5, Collections.singletonList(deep)).get(0).reason);
    }

    @Test
    void theUndergroundPartCheckNeedsSolidRockInItsArea() {
        StructureType type = crypt(32, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        PlacementLedger ledger = ledger();
        Placement p = first(type, new World(), ledger).placement;
        assertNotNull(p);
        Template template = type.templates().get(0);
        Part part = p.parts().get(0);
        Box area = part.area();
        assertNull(PartBuilder.check(new Ground(64), ledger, p, part, type, template, area).reason, "solid rock passes");
        Box inArea = p.structureSpace().bounds().withinColumns(area);
        Ground cave = new Ground(64);
        cave.cave = new int[] {inArea.minX(), p.anchorY() + 8, inArea.minZ()};
        PartBuilder.Check open = PartBuilder.check(cave, ledger, p, part, type, template, area);
        assertEquals("ground changed", open.reason, "a hole in the cover");
        cave.wood = true;
        assertNull(PartBuilder.check(cave, ledger, p, part, type, template, area).reason, "a trunk in the cover");
        for (int y = inArea.minY(); y <= inArea.maxY(); y++) {
            cave.cave[1] = y;
            assertNull(PartBuilder.check(cave, ledger, p, part, type, template, area).reason, "a trunk in its space at " + y);
        }
        cave.cave[1] = inArea.maxY() + 1;
        assertNull(PartBuilder.check(cave, ledger, p, part, type, template, area).reason, "a trunk right above its space");
        cave.wood = false;
        assertTrue(open.detail.contains("not solid ground"), open.detail);
        Ground elsewhere = new Ground(64);
        elsewhere.cave = new int[] {area.maxX() + 5, p.anchorY() + 2, area.minZ()};
        assertNull(PartBuilder.check(elsewhere, ledger, p, part, type, template, area).reason, "a hole outside the area is the other part's");
        // A hole 2 blocks beside the space, inside the area: outside the shell of 1 the placement was approved with.
        Box space = p.structureSpace().bounds();
        int[] beside = space.minX() - 2 >= area.minX() ? new int[] {space.minX() - 2, p.anchorY() + 2, inArea.minZ()}
                : new int[] {space.maxX() + 2, p.anchorY() + 2, inArea.minZ()};
        assertTrue(beside[0] >= area.minX() && beside[0] <= area.maxX(), "the hole is in the part's area");
        Ground near = new Ground(64);
        near.cave = beside;
        StructureType wider = crypt(32, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40).undergroundShell(3));
        assertNull(PartBuilder.check(near, ledger, p, part, wider, template, area).reason,
                "checked against the shell it was approved with, not the wider one its type has now");
        Ground touching = new Ground(64);
        touching.cave = new int[] {beside[0] < space.minX() ? beside[0] + 1 : beside[0] - 1, beside[1], beside[2]};
        assertEquals("ground changed", PartBuilder.check(touching, ledger, p, part, wider, template, area).reason, "a hole in its shell of 1");
    }

    // The check of a part before it is written.

    /** Real ground of the part's area: flat at the given height, all new terrain unless set. */
    private static final class Ground implements Terrain {
        final int height;
        boolean liquid;
        boolean oldChunks;
        /** When set, the chunks of this x are old terrain. */
        @Nullable
        Integer oldChunkX;
        /** When set, this block is open (a cave) for the underground rule. */
        @Nullable
        int[] cave;
        /** The block at {@link #cave} is a log. */
        boolean wood;
        /** When set, the column of this block reaches up to it. */
        @Nullable
        int[] hill;

        Ground(int height) {
            this.height = height;
        }

        @Override
        public net.minecraft.block.state.IBlockState block(int x, int y, int z) {
            return wood && x == cave[0] && y == cave[1] && z == cave[2] ? net.minecraft.init.Blocks.LOG.getDefaultState() : null;
        }

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public String dimensionType() {
            return "overworld";
        }

        @Override
        public boolean roofed() {
            return false;
        }

        @Override
        public int usableHeight() {
            return 256;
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
            return !oldChunks && (oldChunkX == null || chunkX != oldChunkX);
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
        public int highestSurface(int x, int z) {
            return hill != null && hill[0] == x && hill[2] == z ? hill[1] : height;
        }

        @Override
        public int seaSurface() {
            return 62;
        }

        @Override
        public int waterDepth(int x, int z) {
            return 0;
        }

        @Override
        public String surfaceReadable(int chunkX, int chunkZ) {
            return null;
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            return OpenSpace.Cell.of(undergroundKind(x, y, z), true);
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            if (cave != null && cave[0] == x && cave[1] == y && cave[2] == z) {
                return ChunkSummary.Kind.OPEN;
            }
            return y > height || y < 0 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        }

        @Override
        public String readable(int chunkX, int chunkZ) {
            return null;
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public java.util.List<net.minecraft.util.math.ChunkPos> populating() {
            return java.util.Collections.emptyList();
        }

        @Override
        public boolean decorationRunning() {
            return false;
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
        public int[] spawn() {
            throw new UnsupportedOperationException();
        }

        @Override
        public String knowStarts(Box columns) {
            return null;
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, java.util.function.Function<VanillaStructureIndex.Piece, Box> form) {
            return Collections.emptyList();
        }
    }

    Placement planned(StructureType type, PlacementLedger ledger) {
        CandidatePlanner.Outcome o = first(type, new World(), ledger);
        assertNotNull(o.placement);
        return o.placement;
    }

    /** The planned band is y 58 to 64: a trunk that fills up to 3 blocks right below it is a tree, everything else a hole that is built over. */
    @Test
    void aTrunkSetIntoTheGroundIsATreeAndNotAHole() {
        trunksUnder(hall(StructureTypeSpec.builder().chance(1).spacing(0)));
        // The foundation of this one reaches the lowest planned ground and no deeper.
        trunksUnder(hall(StructureTypeSpec.builder().chance(1).spacing(0).foundationDepth(5)));
    }

    private void trunksUnder(StructureType type) {
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        Template template = type.templates().get(0);
        Part part = p.parts().get(p.parts().size() - 1);
        Box area = part.area();
        int x = Math.max(area.minX(), p.structureSpace().bounds().minX());
        int z = Math.max(area.minZ(), p.structureSpace().bounds().minZ());
        long column = CandidatePlannerTest.FakeTerrain.key(x, z);
        for (int ground = 57; ground >= 53; ground--) {
            for (int wood = ground; wood <= 60; wood++) {
                CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
                land.ground.put(column, ground);
                land.trunks.put(column, wood);
                PartBuilder.Check check = PartBuilder.check(land, ledger, p, part, type, template, area);
                String which = "ground " + ground + ", wood up to " + wood;
                assertNull(check.reason, which + ": " + check.detail);
                if (ground >= 55 && wood >= 58) {
                    for (int y = ground + 1; y < 64; y++) {
                        assertTrue(check.extra.contains(x, y, z), which + ": the foundation takes the place of the wood at " + y);
                    }
                    assertFalse(check.extra.contains(x, ground, z), which);
                } else {
                    assertTrue(check.extra.isEmpty(), which + ": built as planned, with nothing below the floor");
                }
            }
        }
    }

    /** The planned foundation of two columns comes again where their ground is gone, and nothing below it. */
    @Test
    void aFewColumnsThatLostTheirGroundAreBuiltAsPlanned() {
        for (int depth : new int[] {5, 16}) {
            StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0).foundationDepth(depth));
            Template template = type.templates().get(0);
            PlacementLedger ledger = ledger();
            CandidatePlannerTest.FakeTerrain plan = new CandidatePlannerTest.FakeTerrain();
            for (int x = -100; x < 100; x++) {
                for (int z = -100; z < 100; z++) {
                    plan.ground.put(CandidatePlannerTest.FakeTerrain.key(x, z), x % 2 == 0 ? 60 : 64);
                }
            }
            Placement p = new CandidatePlanner(new GenerationStats(), log, null, null, null, null, null, null, new ServerRunRules(null, null, null)).evaluateTest(plan, ledger, type, 0, 0, Rotation.NONE).placement;
            assertNotNull(p);
            Part part = p.parts().stream().filter(o -> Box.between(o.area().minX(), 0, o.area().minZ(), o.area().maxX(), 0, o.area().maxZ())
                    .equals(Box.between(8, 0, 8, 23, 0, 23))).findFirst().get();
            assertEquals(64, p.anchorY());
            for (int lost : new int[] {1, 64, 65}) {
                CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
                land.ground.putAll(plan.ground);
                for (int i = 0; i < lost; i++) {
                    land.ground.put(CandidatePlannerTest.FakeTerrain.key(8 + i % 16, 8 + i / 16), 20);
                }
                PartBuilder.Check check = PartBuilder.check(land, ledger, p, part, type, template, part.area());
                if (lost > 64) {
                    assertEquals("ground changed", check.reason);
                    assertEquals("65 columns lost their ground, the first at 8 8; at most 64 of a part may", check.detail);
                    continue;
                }
                assertNull(check.reason, lost + " columns: " + check.detail);
                assertTrue(check.extra.isEmpty(), "nothing the plan did not record");
                Map<String, Integer> filled = new HashMap<>();
                for (Foundation.Fill fill : check.foundation.fills()) {
                    assertEquals(63, fill.box.maxY());
                    filled.put(fill.box.minX() + " " + fill.box.minZ(), fill.box.minY());
                }
                for (int x = 8; x < 24; x++) {
                    for (int z = 8; z < 24; z++) {
                        assertEquals(x % 2 == 0 ? Integer.valueOf(61) : null, filled.get(x + " " + z), lost + " columns, at " + x + " " + z);
                    }
                }
            }
            // The land may lie in its band and still hold nothing up, such as gravel over a cave.
            for (int lost : new int[] {64, 65}) {
                CandidatePlannerTest.FakeTerrain gravel = new CandidatePlannerTest.FakeTerrain() {
                    @Override
                    public int groundBelow(int x, int y, int z, int limit) {
                        return x >= 8 && x < 24 && (z - 8) * 16 + x - 8 < lost && z >= 8 ? NONE : super.groundBelow(x, y, z, limit);
                    }
                };
                gravel.ground.putAll(plan.ground);
                PartBuilder.Check check = PartBuilder.check(gravel, ledger, p, part, type, template, part.area());
                assertEquals(lost > 64 ? "ground changed" : null, check.reason, lost + " columns");
                // Both kinds of loss count together, and a column with both counts once.
                for (int low : new int[] {63, 64, 255}) {
                    gravel.ground.put(CandidatePlannerTest.FakeTerrain.key(8 + low % 16, 8 + low / 16), 20);
                    assertEquals(lost > 64 || low > 63 ? "ground changed" : null,
                            PartBuilder.check(gravel, ledger, p, part, type, template, part.area()).reason, lost + " columns, and the one with number " + low);
                    gravel.ground.put(CandidatePlannerTest.FakeTerrain.key(8 + low % 16, 8 + low / 16), low % 2 == 0 ? 60 : 64);
                }
            }
            // Trunks are no lost ground, however many there are.
            CandidatePlannerTest.FakeTerrain wood = new CandidatePlannerTest.FakeTerrain();
            wood.ground.putAll(plan.ground);
            for (int i = 0; i < 100; i++) {
                long column = CandidatePlannerTest.FakeTerrain.key(8 + i % 16, 8 + i / 16);
                wood.ground.put(column, 56);
                wood.trunks.put(column, 60);
            }
            assertNull(PartBuilder.check(wood, ledger, p, part, type, template, part.area()).reason, "100 trunks");
            // Neither is a boulder that rests on land below the band, beside as many lost columns as a part may have.
            CandidatePlannerTest.FakeTerrain rests = new CandidatePlannerTest.FakeTerrain();
            rests.ground.putAll(plan.ground);
            for (int i = 0; i < 64; i++) {
                rests.ground.put(CandidatePlannerTest.FakeTerrain.key(8 + i % 16, 8 + i / 16), 20);
            }
            rests.ground.put(CandidatePlannerTest.FakeTerrain.key(8, 12), 57);
            for (int y = 58; y <= 66; y++) {
                rests.stones.add("8," + y + ",12");
            }
            assertNull(PartBuilder.check(rests, ledger, p, part, type, template, part.area()).reason, "a boulder on land and 64 lost columns");
            rests.stones.remove("8,58,12");
            assertEquals("ground changed", PartBuilder.check(rests, ledger, p, part, type, template, part.area()).reason, "a boulder over a gap and 64 lost columns");
        }
    }

    /** The planned band is y 58 to 64: what a boulder hides is asked, what else rises above the band is refused. */
    @Test
    void aBoulderOnTheGroundIsPassedAndTheGroundUnderItCounts() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        Template template = type.templates().get(0);
        Part part = p.parts().get(p.parts().size() - 1);
        Box area = part.area();
        int x = Math.max(area.minX(), p.structureSpace().bounds().minX());
        int z = Math.max(area.minZ(), p.structureSpace().bounds().minZ());
        long column = CandidatePlannerTest.FakeTerrain.key(x, z);
        for (int ground = 56; ground <= 64; ground++) {
            CandidatePlannerTest.FakeTerrain bare = new CandidatePlannerTest.FakeTerrain();
            bare.ground.put(column, ground);
            VolumeSet fill = PartBuilder.check(bare, ledger, p, part, type, template, area).extra;
            for (int top = 65; top <= 69; top++) {
                CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
                land.ground.put(column, ground);
                for (int y = 65; y <= top; y++) {
                    land.stones.add(x + "," + y + "," + z);
                }
                PartBuilder.Check check = PartBuilder.check(land, ledger, p, part, type, template, area);
                String which = "ground " + ground + ", boulder up to " + top;
                assertNull(check.reason, which + ": " + check.detail);
                assertEquals(fill.boxes(), check.extra.boxes(), which + ": the same foundation as without the boulder");
            }
        }
        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
        land.stones.add(x + ",65," + z);
        land.stones.add(x + ",68," + z);
        assertNull(PartBuilder.check(land, ledger, p, part, type, template, area).reason, "open space in a boulder");
        land.plants.add(x + ",66," + z);
        assertEquals("ground changed", PartBuilder.check(land, ledger, p, part, type, template, area).reason, "another block in a boulder");
        CandidatePlannerTest.FakeTerrain hill = new CandidatePlannerTest.FakeTerrain();
        hill.ground.put(column, 65);
        assertEquals("ground changed", PartBuilder.check(hill, ledger, p, part, type, template, area).reason, "any other rise");
        CandidatePlannerTest.FakeTerrain hole = new CandidatePlannerTest.FakeTerrain();
        hole.ground.put(column, 40);
        hole.stones.add(x + ",65," + z);
        PartBuilder.Check missing = PartBuilder.check(hole, ledger, p, part, type, template, area);
        assertNull(missing.reason, missing.detail);
        assertTrue(missing.extra.isEmpty(), "built over the hole as planned");
        for (OpenSpace.Cell liquid : new OpenSpace.Cell[] {OpenSpace.Cell.WATER, OpenSpace.Cell.LAVA}) {
            for (int y : new int[] {41, 50, 54}) {
                hole.liquids.clear();
                hole.liquids.put(x + "," + y + "," + z, liquid);
                assertEquals("ground changed", PartBuilder.check(hole, ledger, p, part, type, template, area).reason, liquid + " at " + y + " deep under a boulder");
            }
        }
        for (boolean water : new boolean[] {false, true}) {
            StructureType wetter = hall(StructureTypeSpec.builder().chance(1).spacing(0).allowWater(water));
            PlacementLedger own = ledger();
            Placement there = planned(wetter, own);
            for (OpenSpace.Cell liquid : new OpenSpace.Cell[] {OpenSpace.Cell.WATER, OpenSpace.Cell.LAVA}) {
                for (int y = 61; y <= 65; y++) {
                    CandidatePlannerTest.FakeTerrain wet = new CandidatePlannerTest.FakeTerrain();
                    long at = CandidatePlannerTest.FakeTerrain.key(there.anchorX(), there.anchorZ());
                    wet.ground.put(at, 60);
                    wet.stones.add(there.anchorX() + ",66," + there.anchorZ());
                    wet.liquids.put(there.anchorX() + "," + y + "," + there.anchorZ(), liquid);
                    Part first = there.parts().stream().filter(o -> o.area().contains(there.anchorX(), o.area().minY(), there.anchorZ())).findFirst().get();
                    assertEquals(water && liquid == OpenSpace.Cell.WATER ? null : "ground changed",
                            PartBuilder.check(wet, own, there, first, wetter, wetter.templates().get(0), first.area()).reason,
                            liquid + " at " + y + " under a boulder, water allowed " + water);
                }
            }
        }
    }

    @Test
    void aBoulderThatReachesIntoTheBandHidesNoLiquid() {
        for (boolean water : new boolean[] {false, true}) {
            StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0).allowWater(water));
            PlacementLedger ledger = ledger();
            Placement p = planned(type, ledger);
            int x = p.anchorX();
            int z = p.anchorZ();
            Part part = p.parts().stream().filter(o -> o.area().contains(x, o.area().minY(), z)).findFirst().get();
            for (int bottom = 50; bottom <= 65; bottom++) {
                for (int ground = 44; ground < bottom; ground++) {
                    for (OpenSpace.Cell between : new OpenSpace.Cell[] {OpenSpace.Cell.OPEN, OpenSpace.Cell.WATER, OpenSpace.Cell.LAVA}) {
                        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
                        land.ground.put(CandidatePlannerTest.FakeTerrain.key(x, z), ground);
                        for (int y = bottom; y <= 67; y++) {
                            land.stones.add(x + "," + y + "," + z);
                        }
                        if (between != OpenSpace.Cell.OPEN && ground < bottom - 1) {
                            land.liquids.put(x + "," + (bottom - 1) + "," + z, between);
                        }
                        boolean rests = ground == bottom - 1;
                        boolean dry = between == OpenSpace.Cell.OPEN || water && between == OpenSpace.Cell.WATER;
                        assertEquals(rests || dry ? null : "ground changed",
                                PartBuilder.check(land, ledger, p, part, type, type.templates().get(0), part.area()).reason,
                                "boulder y " + bottom + " to 67, ground " + ground + ", " + between + " between, water allowed " + water);
                    }
                }
            }
        }
    }

    @Test
    void aBoulderInARouteBelowTheHighestPlannedGroundIsARiseToo() {
        for (boolean cleared : new boolean[] {false, true}) {
            Declarations yard = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                    Collections.singletonList(new com.mahghuuuls.structureabstractions.definition.AccessVolume(Box.between(0, 1, 0, 0, 2, 0), VolumeSet.empty())),
                    cleared ? VolumeSet.of(Box.between(0, 1, 0, 0, 2, 0)) : VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
            Template template = new Template(HALL, 48, 3, 48, floor(48).blocks(), yard);
            StructureType type = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).spacing(0).hillsideExcavation(true).build(),
                    Collections.singletonList(template), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
            PlacementLedger ledger = ledger();
            Placement p = planned(type, ledger);
            int highest = SurfaceMode.groundBand(true, p.anchorY(), p.planGroundVariation())[1];
            assertTrue(highest > p.anchorY() + 2, "the route lies below the highest planned ground");
            CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
            for (int y = p.anchorY() + 1; y <= highest + 1; y++) {
                land.stones.add(p.anchorX() + "," + y + "," + p.anchorZ());
            }
            Part part = p.parts().stream().filter(o -> o.area().contains(p.anchorX(), o.area().minY(), p.anchorZ())).findFirst().get();
            assertEquals(cleared ? null : "ground changed", PartBuilder.check(land, ledger, p, part, type, template, part.area()).reason, "cleared " + cleared);
        }
    }

    @Test
    void aBoulderInAnEntranceRouteThatIsNotClearedIsARise() {
        for (boolean cleared : new boolean[] {false, true}) {
            Declarations yard = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                    Collections.singletonList(new com.mahghuuuls.structureabstractions.definition.AccessVolume(Box.between(0, 1, 0, 0, 2, 0), VolumeSet.empty())),
                    cleared ? VolumeSet.of(Box.between(0, 1, 0, 0, 2, 0)) : VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
            Template template = new Template(HALL, 48, 3, 48, floor(48).blocks(), yard);
            StructureType type = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).spacing(0).build(),
                    Collections.singletonList(template), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
            PlacementLedger ledger = ledger();
            Placement p = planned(type, ledger);
            for (int[] at : new int[][] {{0, 65, 0}, {0, 66, 0}, {0, 67, 1}, {1, 65, 0}}) {
                CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
                land.stones.add((p.anchorX() + at[0]) + "," + (at[1] + at[2]) + "," + p.anchorZ());
                boolean inRoute = at[0] == 0 && at[1] + at[2] <= 66;
                String reason = null;
                for (Part part : p.parts()) {
                    PartBuilder.Check check = PartBuilder.check(land, ledger, p, part, type, template, part.area());
                    reason = reason == null ? check.reason : reason;
                }
                assertEquals(inRoute && !cleared ? "ground changed" : null, reason, "cleared " + cleared + ", boulder at " + java.util.Arrays.toString(at));
            }
        }
    }

    @Test
    void thePlanCountsABoulderAsGround() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
        Placement flat = planner.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE).placement;
        assertNotNull(flat);
        land.stones.add(flat.structureSpace().bounds().minX() + ",66," + flat.structureSpace().bounds().minZ());
        Placement raised = planner.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE).placement;
        assertNotNull(raised);
        assertEquals(flat.anchorY() + 2, raised.anchorY());
    }

    @Test
    void thePlanCountsATrunkInTheGroundAsBefore() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        for (boolean wood : new boolean[] {false, true}) {
            CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
            CandidatePlanner.Outcome flat = planner.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE);
            assertNotNull(flat.placement, flat.reason + " " + flat.detail);
            Box space = flat.placement.structureSpace().bounds();
            long column = CandidatePlannerTest.FakeTerrain.key(space.minX(), space.minZ());
            land.ground.put(column, 57);
            if (wood) {
                land.trunks.put(column, 60);
            }
            assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE).reason, "wood " + wood);
        }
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
        assertTrue(far.detail.contains("columns lost their ground, the first at "), "7 lower is outside the variation of 6 for a 48 wide type: " + far.detail);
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
        LedgerTestAccess.recordExternal(ledger, "rc", "well", Box.between(written.minX(), written.minY(), written.minZ(), written.minX(), written.maxY(), written.minZ()),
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

    /** Every chunk loaded unless listed unloaded; populated and saved only when listed (a loaded chunk is saved). */
    private static final class Chunks implements PartBuilder.ChunkStatus {
        final Set<Long> unloaded = new HashSet<>();
        final Set<Long> populated = new HashSet<>();
        final Set<Long> saved = new HashSet<>();

        static long key(int chunkX, int chunkZ) {
            return ChunkPos.asLong(chunkX, chunkZ);
        }

        @Override
        public boolean loaded(int chunkX, int chunkZ) {
            return !unloaded.contains(key(chunkX, chunkZ));
        }

        @Override
        public boolean populated(int chunkX, int chunkZ) {
            return loaded(chunkX, chunkZ) && populated.contains(key(chunkX, chunkZ));
        }

        @Override
        public boolean saved(int chunkX, int chunkZ) {
            return loaded(chunkX, chunkZ) || saved.contains(key(chunkX, chunkZ));
        }
    }

    /** A planned hall with its first part built and its second stopped by its check. */
    private Placement stoppedHall(StructureType type, PlacementLedger ledger) {
        Placement p = planned(type, ledger);
        assertTrue(p.parts().size() > 3, "a hall of several parts");
        ledger.setPartState(p, p.parts().get(0), PartState.BUILT);
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        ledger.setPartState(p, p.parts().get(1), PartState.FAILED);
        ledger.setState(p, PlacementState.SUSPENDED, "ground changed");
        return p;
    }

    @Test
    void aRetryOfARequestedPlacementWaitsForEveryChunkAsGenerationNeverBuildsItsParts() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        Template template = type.templates().get(0);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Placement p = new CandidatePlanner(stats, log, null, null, null, null, null, null, new ServerRunRules(null, null, null)).evaluateRequest(new Ground(64), CandidatePlannerTest.LAND, ledger, type, 0, 0, Rotation.NONE, "a").placement;
        ledger.setState(p, PlacementState.SUSPENDED, "error while building");
        Chunks chunks = new Chunks();
        for (Part part : p.parts().subList(1, p.parts().size())) {
            chunks.populated.add(Chunks.key(part.chunkX(), part.chunkZ()));
        }
        assertEquals(PartBuilder.STAND_NEAR, PartBuilder.planRetry(new Ground(64), chunks, ledger, p, type, template).refusal);
        ledger.setPartState(p, p.parts().get(0), PartState.FAILED);
        assertEquals(PartBuilder.STAND_NEAR, PartBuilder.planRetry(new Ground(64), chunks, ledger, p, type, template).refusal, "a stopped part too");
        chunks.populated.add(Chunks.key(p.parts().get(0).chunkX(), p.parts().get(0).chunkZ()));
        assertEquals(p.parts(), PartBuilder.planRetry(new Ground(64), chunks, ledger, p, type, template).parts);
    }

    @Test
    void aRequestedPlacementInPartsThatWasSavedFinishedHasEveryPartBuilt() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Placement p = new CandidatePlanner(stats, log, null, null, null, null, null, null, new ServerRunRules(null, null, null)).evaluateRequest(new Ground(64), CandidatePlannerTest.LAND, ledger, type, 0, 0, Rotation.NONE, "a").placement;
        LedgerTestAccess.openAgain(ledger, true);
        assertEquals(PlacementState.COMPLETED, p.state());
        assertEquals(p.parts().size(), p.partsBuilt(), "the record was saved before the parts were built");
        assertTrue(p.request().sure());
    }

    @Test
    void aRetryFindsWhatIsGoneOfAPartRecordedAsBuilt() {
        // Stripes of floor, one column of it with a foundation; the build clears the two layers above and between them, and an entrance route runs there.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 48; x += 2) {
            for (int z = 0; z < 48; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
            }
        }
        Declarations yard = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                Collections.singletonList(new com.mahghuuuls.structureabstractions.definition.AccessVolume(Box.between(0, 1, 0, 0, 2, 0), VolumeSet.empty())),
                VolumeSet.of(Box.between(0, 1, 0, 47, 2, 47)), VolumeSet.empty(), VolumeSet.empty());
        StructureType type = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).spacing(0).build(),
                Collections.singletonList(new Template(HALL, 48, 3, 48, TemplateBlocks.of(blocks), yard)), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        PlacementLedger ledger = ledger();
        Placement p = stoppedHall(type, ledger);
        Template template = type.templates().get(0);
        int y = p.anchorY();
        BlockPos fill = new BlockPos(p.anchorX(), y - 1, p.anchorZ() + 1);
        assertNull(ledger.extendFoundation(p, VolumeSet.of(Box.between(fill.getX(), y - 1, fill.getZ(), fill.getX(), y - 1, fill.getZ()))));
        Map<BlockPos, net.minecraft.block.Block> world = new HashMap<>();
        BuiltBlocks.Blocks blocksThere = new BuiltBlocks.Blocks() {
            @Override
            public net.minecraft.block.Block at(BlockPos at) {
                return world.getOrDefault(at, Blocks.AIR);
            }

            @Override
            public boolean air(BlockPos at) {
                return at(at) == Blocks.AIR;
            }
        };
        BuiltBlocks all = BuiltBlocks.of(template, p);
        for (int cx = all.columns().minX() >> 4; cx <= all.columns().maxX() >> 4; cx++) {
            for (int cz = all.columns().minZ() >> 4; cz <= all.columns().maxZ() >> 4; cz++) {
                all.in(cx, cz).forEach((x, by, z, state) -> world.put(new BlockPos(x, by, z), state.getBlock()));
            }
        }
        assertNull(PartBuilder.builtPartsChanged(p, template, blocksThere));

        Part built = p.parts().get(0);
        java.util.function.Predicate<BlockPos> inBuilt = at -> p.part(Box.populationAreaChunk(at.getX()), Box.populationAreaChunk(at.getZ())) == built;
        List<BlockPos> floor = new ArrayList<>();
        List<BlockPos> cleared = new ArrayList<>();
        for (int x = 0; x < 48; x++) {
            for (int z = 0; z < 48; z++) {
                (x % 2 == 0 ? floor : cleared).add(new BlockPos(p.anchorX() + x, x % 2 == 0 ? y : y + 1, p.anchorZ() + z));
            }
        }
        for (List<BlockPos> cells : Arrays.asList(floor, cleared, Collections.singletonList(fill))) {
            int counted = 0;
            for (BlockPos at : cells) {
                net.minecraft.block.Block before = world.get(at);
                world.put(at, Blocks.DIRT);
                String changed = PartBuilder.builtPartsChanged(p, template, blocksThere);
                assertEquals(inBuilt.test(at), changed != null, "only a part recorded as built must be as it was: " + at);
                if (changed != null) {
                    counted++;
                    assertTrue(changed.contains(at.getX() + " " + at.getY() + " " + at.getZ()) && changed.contains("minecraft:dirt"), changed);
                }
                if (before == null) {
                    world.remove(at);
                } else {
                    world.put(at, before);
                }
            }
            assertTrue(counted > 0, "the built part holds some of them");
        }
        assertEquals(1, p.accessRoutes().size());
        world.put(new BlockPos(p.accessRoutes().get(0).minX(), y + 1, p.accessRoutes().get(0).minZ()), Blocks.DIRT);
        assertNull(PartBuilder.builtPartsChanged(p, template, blocksThere), "an entrance route has its own check");
    }

    @Test
    void whatABuildPlacedIsTheSameChunkByChunkAsWrittenOneBlockAfterTheOther() {
        int sizeX = 41;
        int sizeZ = 35;
        List<TemplateBlock> blocks = new ArrayList<>();
        IBlockState[] kinds = {Blocks.LOG.getDefaultState().withProperty(net.minecraft.block.BlockLog.LOG_AXIS, net.minecraft.block.BlockLog.EnumAxis.X),
                Blocks.OAK_STAIRS.getDefaultState(), Blocks.STONEBRICK.getDefaultState(), Blocks.SAND.getDefaultState(), Blocks.PLANKS.getDefaultState()};
        java.util.Random random = new java.util.Random(7);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < sizeX; x++) {
                for (int z = 0; z < sizeZ; z++) {
                    if (y == 0 || random.nextInt(3) > 0) {
                        blocks.add(new TemplateBlock(x, y, z, kinds[random.nextInt(kinds.length)], null, false));
                    }
                }
            }
        }
        // A file may name a place twice: the later block counts.
        for (int x = 0; x < sizeX; x += 3) {
            blocks.add(new TemplateBlock(x, 1, x % sizeZ, Blocks.GLASS.getDefaultState(), null, false));
        }
        Declarations cleared = new Declarations(0, VolumeSet.empty(), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.of(Box.between(0, 4, 0, sizeX - 1, 5, sizeZ - 1)), VolumeSet.empty(), VolumeSet.empty());
        StructureType type = new StructureType(HALL, StructureTypeSpec.builder().template(HALL).chance(1).spacing(0).build(),
                Collections.singletonList(new Template(HALL, sizeX, 7, sizeZ, TemplateBlocks.of(blocks), cleared)), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
        Template template = type.templates().get(0);
        for (Rotation rotation : Rotation.values()) {
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            Placement p = new CandidatePlanner(stats, log, null, null, null, null, null, null, new ServerRunRules(null, null, null)).evaluateRequest(new Ground(64), CandidatePlannerTest.LAND, ledger, type,
                    -20, -10, rotation, "a").placement;
            assertNotNull(p, rotation + " fits");
            int y = p.anchorY();
            Map<BlockPos, IBlockState> foundation = new HashMap<>();
            List<Box> filled = new ArrayList<>();
            for (TemplateBlock floor : blocks.subList(0, sizeX * sizeZ)) {
                int depth = random.nextInt(4);
                BlockPos at = turned(p, floor, sizeX, sizeZ);
                for (int d = 1; d <= depth; d++) {
                    // Stairs and sand are not repeated downward.
                    boolean repeated = floor.state().getBlock() != Blocks.OAK_STAIRS && floor.state().getBlock() != Blocks.SAND;
                    foundation.put(at.down(d), repeated ? floor.state().withRotation(p.rotation()) : Blocks.COBBLESTONE.getDefaultState());
                    filled.add(Box.between(at.getX(), y - d, at.getZ(), at.getX(), y - d, at.getZ()));
                }
            }
            assertNull(ledger.extendFoundation(p, VolumeSet.of(filled.toArray(new Box[0]))));

            Map<BlockPos, IBlockState> whole = new HashMap<>(foundation);
            Map<BlockPos, IBlockState> withoutFoundation = new HashMap<>();
            Map<BlockPos, IBlockState> half = new HashMap<>(foundation);
            for (int i = 0; i < blocks.size(); i++) {
                BlockPos at = turned(p, blocks.get(i), sizeX, sizeZ);
                IBlockState state = blocks.get(i).state().withRotation(p.rotation());
                whole.put(at, state);
                withoutFoundation.put(at, state);
                if (i < blocks.size() / 2) {
                    half.put(at, state);
                }
            }
            assertEquals(whole, everyChunk(BuiltBlocks.of(template, p)), rotation + "");
            assertEquals(withoutFoundation, everyChunk(BuiltBlocks.ofTemplateOnly(template, p)), rotation + " without foundation");

            // The world as a build that stopped half way left it, and then as a finished one did: each of their blocks is asked for, and nothing else.
            for (boolean finished : new boolean[] {false, true}) {
                Map<BlockPos, IBlockState> world = finished ? whole : half;
                int written = finished ? blocks.size() : blocks.size() / 2;
                assertNull(changed(template, p, written, world), rotation + " finished " + finished);
                List<BlockPos> asked = new ArrayList<>();
                for (int side = 0; side < 4; side++) {
                    int x = p.anchorX() + (side % 2 == 0 ? 0 : (rotation.quarterTurns() % 2 == 0 ? sizeX : sizeZ) - 1);
                    int z = p.anchorZ() + (side < 2 ? 0 : (rotation.quarterTurns() % 2 == 0 ? sizeZ : sizeX) - 1);
                    asked.add(new BlockPos(x, y, z));
                    asked.add(new BlockPos(x, y + 5, z));
                }
                List<BlockPos> placed = new ArrayList<>(world.keySet());
                placed.sort(null);
                for (int i = 0; i < 40; i++) {
                    asked.add(placed.get(random.nextInt(placed.size())));
                }
                for (BlockPos at : asked) {
                    IBlockState before = world.put(at, Blocks.DIRT.getDefaultState());
                    assertNotNull(changed(template, p, written, world), rotation + " finished " + finished + " at " + at);
                    if (before == null) {
                        world.remove(at);
                    } else {
                        world.put(at, before);
                    }
                }
            }
        }
    }

    /** Where a template block goes, worked out here on its own. */
    private static BlockPos turned(Placement p, TemplateBlock b, int sizeX, int sizeZ) {
        int[] at = {b.x(), b.z()};
        int[] size = {sizeX, sizeZ};
        for (int turn = 0; turn < p.libraryRotation().quarterTurns(); turn++) {
            at = new int[] {size[1] - 1 - at[1], at[0]};
            size = new int[] {size[1], size[0]};
        }
        return new BlockPos(p.anchorX() + at[0], p.anchorY() + b.y(), p.anchorZ() + at[1]);
    }

    /** Every block, asked for chunk by chunk, also in the chunks around, which must hold none. */
    private static Map<BlockPos, IBlockState> everyChunk(BuiltBlocks built) {
        Map<BlockPos, IBlockState> found = new HashMap<>();
        for (int cx = (built.columns().minX() >> 4) - 1; cx <= (built.columns().maxX() >> 4) + 1; cx++) {
            for (int cz = (built.columns().minZ() >> 4) - 1; cz <= (built.columns().maxZ() >> 4) + 1; cz++) {
                built.in(cx, cz).forEach((x, y, z, state) -> found.put(new BlockPos(x, y, z), state));
            }
        }
        return found;
    }

    @Nullable
    private static String changed(Template template, Placement p, int written, Map<BlockPos, IBlockState> world) {
        return BuiltBlocks.changed(template, p, written, at -> true, new BuiltBlocks.Blocks() {
            @Override
            public net.minecraft.block.Block at(BlockPos at) {
                IBlockState state = world.get(at);
                return state == null ? Blocks.AIR : state.getBlock();
            }

            @Override
            public boolean air(BlockPos at) {
                return !world.containsKey(at);
            }
        });
    }

    @Test
    void aRetryChecksTheStoppedPartAgainAndThePartsWhosePopulationWentBy() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = stoppedHall(type, ledger);
        Template template = type.templates().get(0);
        Part stopped = p.parts().get(1);
        Part wentBy = p.parts().get(2);
        Chunks chunks = new Chunks();
        chunks.populated.add(Chunks.key(stopped.chunkX(), stopped.chunkZ()));

        PartBuilder.Retry still = PartBuilder.planRetry(new Ground(65), chunks, ledger, p, type, template);
        assertEquals(stopped, still.failed, "the cause is still there");
        assertEquals("ground changed", still.failure.reason);
        assertTrue(still.parts.isEmpty(), "nothing to write");

        PartBuilder.Retry fixed = PartBuilder.planRetry(new Ground(64), chunks, ledger, p, type, template);
        assertNull(fixed.refusal);
        assertNull(fixed.failed);
        assertEquals(Collections.singletonList(stopped), fixed.parts, "only the stopped part: the others have not populated");
        assertEquals(1, fixed.checks.size());

        chunks.populated.add(Chunks.key(wentBy.chunkX(), wentBy.chunkZ()));
        assertEquals(Arrays.asList(stopped, wentBy), PartBuilder.planRetry(new Ground(64), chunks, ledger, p, type, template).parts,
                "a part whose population went by while the placement was suspended is written with it");

        Ground old = new Ground(64);
        old.oldChunks = true;
        assertEquals("old terrain", PartBuilder.planRetry(old, chunks, ledger, p, type, template).failure.reason);

        assertEquals(PlacementState.SUSPENDED, p.state(), "working out a retry changes nothing");
        assertEquals(PartState.FAILED, stopped.state());
        assertEquals(PartState.PENDING, wentBy.state());
        assertEquals(PartState.BUILT, p.parts().get(0).state());
    }

    @Test
    void aRetryNeedsTheChunksOfItsPartsLoaded() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = stoppedHall(type, ledger);
        Template template = type.templates().get(0);
        Part stopped = p.parts().get(1);
        Part last = p.parts().get(p.parts().size() - 1);

        Chunks far = new Chunks();
        far.unloaded.add(Chunks.key(stopped.chunkX() + 1, stopped.chunkZ() + 1));
        PartBuilder.Retry standNear = PartBuilder.planRetry(new Ground(64), far, ledger, p, type, template);
        assertEquals(PartBuilder.STAND_NEAR, standNear.refusal, "a population area spans the next chunk on each axis too");
        assertTrue(standNear.forNow, "standing near is a refusal for now");

        Chunks notGenerated = new Chunks();
        notGenerated.unloaded.add(Chunks.key(last.chunkX(), last.chunkZ()));
        PartBuilder.Retry waits = PartBuilder.planRetry(new Ground(64), notGenerated, ledger, p, type, template);
        assertNull(waits.refusal, "a pending part whose chunk was never generated waits for its population");
        assertEquals(Collections.singletonList(stopped), waits.parts);

        Chunks savedFar = new Chunks();
        savedFar.unloaded.add(Chunks.key(last.chunkX(), last.chunkZ()));
        savedFar.saved.add(Chunks.key(last.chunkX(), last.chunkZ()));
        assertEquals(PartBuilder.STAND_NEAR, PartBuilder.planRetry(new Ground(64), savedFar, ledger, p, type, template).refusal,
                "whether a saved chunk populated cannot be told without loading it");
    }

    @Test
    void aPartStoppedByAPlayersChangeIsNotRetried() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        Template template = type.templates().get(0);
        Part changed = p.parts().get(0);
        assertTrue(ledger.recordPartChange(p, changed, "a player broke minecraft:stone at 1 2 3"));
        ledger.setPartState(p, changed, PartState.FAILED);
        ledger.setState(p, PlacementState.SUSPENDED, "world changed");

        PartBuilder.Retry refused = PartBuilder.planRetry(new Ground(64), new Chunks(), ledger, p, type, template);
        assertNotNull(refused.refusal);
        assertTrue(refused.refusal.contains("a player broke minecraft:stone at 1 2 3") && refused.refusal.endsWith("release it instead"),
                refused.refusal);
        assertFalse(refused.forNow, "a change is not a refusal for now");
        assertTrue(refused.parts.isEmpty());
        assertEquals(PartState.FAILED, changed.state());

        // A pending part changed while the placement was suspended refuses the retry before any part is checked, whether its
        // population went by or not: its check would always stop the placement.
        PlacementLedger other = ledger();
        Placement q = stoppedHall(type, other);
        Part pending = q.parts().get(2);
        assertTrue(other.recordPartChange(q, pending, "an explosion removed minecraft:stone at 4 5 6"), "the change watch keeps watching");
        Ground stillChanged = new Ground(57);
        PartBuilder.Retry waiting = PartBuilder.planRetry(stillChanged, new Chunks(), other, q, type, template);
        assertNotNull(waiting.refusal, "its chunk has not populated");
        assertTrue(waiting.refusal.contains("part " + pending.chunkX() + " " + pending.chunkZ()) && waiting.refusal.endsWith("release it instead"),
                waiting.refusal);
        Chunks chunks = new Chunks();
        chunks.populated.add(Chunks.key(pending.chunkX(), pending.chunkZ()));
        PartBuilder.Retry populated = PartBuilder.planRetry(stillChanged, chunks, other, q, type, template);
        assertEquals(waiting.refusal, populated.refusal, "named before the failed part's ground, which would also stop it");
        assertNull(populated.failed);
        assertEquals(PartState.PENDING, pending.state(), "a refusal changes nothing");
    }

    @Test
    void aChangeInTheStoppedPartWhileSuspendedRefusesTheRetry() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = stoppedHall(type, ledger);
        Template template = type.templates().get(0);
        Part stopped = p.parts().get(1);
        PartBuilder.Retry before = PartBuilder.planRetry(new Ground(64), new Chunks(), ledger, p, type, template);
        assertNull(before.refusal, "control: the stopped part would be retried");
        assertNull(before.failed, "control: its check passes");
        assertTrue(before.parts.contains(stopped));

        assertTrue(ledger.unbuiltPartsIn(stopped.chunkX(), stopped.chunkZ()).contains(p), "the change watch still finds the stopped part");
        assertTrue(ledger.recordPartChange(p, stopped, "a player placed minecraft:chest at 7 8 9"), "and records a change in it");
        PartBuilder.Retry after = PartBuilder.planRetry(new Ground(64), new Chunks(), ledger, p, type, template);
        assertNotNull(after.refusal, "a retry would write over the chest");
        assertTrue(after.refusal.contains("a player placed minecraft:chest at 7 8 9") && after.refusal.endsWith("release it instead"), after.refusal);
        assertTrue(after.parts.isEmpty());
        assertEquals(PartState.FAILED, stopped.state(), "a refusal changes nothing");
    }

    @Test
    void aLargeTestPlacementMeetsARecordedEnvelopeBeforeItsGroundIsRead() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Ground wet = new Ground(64);
        wet.liquid = true;
        assertEquals(RejectionReason.LIQUID, planner.evaluateTest(wet, ledger, type, 0, 0, Rotation.NONE).reason, "control: the ground refuses it");
        // The hall's columns are x and z 0 to 47; the envelope keeps 2 empty columns from its far corner, at a height it never reaches.
        LedgerTestAccess.recordExternal(ledger, "castle", "castle@3,3",
                Box.between(50, 5, 50, 70, 20, 70), java.util.Collections.<Box>emptyList());
        assertEquals(RejectionReason.EXTERNAL, planner.evaluateTest(wet, ledger, type, 0, 0, Rotation.NONE).reason,
                "the recorded envelope is met at any height, before the ground");
        assertEquals(RejectionReason.LIQUID, planner.evaluateTest(wet, ledger, type, -2, -2, Rotation.NONE).reason,
                "4 empty columns away it is the ground again");
    }

    @Test
    void anUndergroundTestPlacementNeedsNewTerrainUnderItsShell() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40));
        // The space is x 16 to 31, chunk 1; its shell of 1 at x 15 lies in chunk 0.
        Ground ground = new Ground(64);
        assertNotEquals(RejectionReason.OLD_TERRAIN, planner.evaluateTest(ground, ledger(), type, 16, 16, Rotation.NONE).reason, "control");
        ground.oldChunkX = 0;
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluateTest(ground, ledger(), type, 16, 16, Rotation.NONE).reason,
                "old terrain under the shell alone");
    }

    @Test
    void cornerChunksAreReadFirst() {
        List<int[]> order = SiteMode.cornersFirst(Box.between(0, 0, 0, 47, 0, 47));
        assertEquals(9, order.size());
        assertEquals("0 0", order.get(0)[0] + " " + order.get(0)[1]);
        assertEquals("2 2", order.get(1)[0] + " " + order.get(1)[1]);
        assertEquals("2 0", order.get(2)[0] + " " + order.get(2)[1]);
        assertEquals("0 2", order.get(3)[0] + " " + order.get(3)[1]);
        assertEquals(1, SiteMode.cornersFirst(Box.between(1, 0, 1, 5, 0, 5)).size());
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
    void twoCandidatesExactlyTheSpacingApartAreBothApproved() {
        // The ledger lets two placements stand exactly the spacing apart, so the higher-ranked of
        // two such candidates must not outrank the other. Find two candidates far from any other.
        StructureType probe = hall(StructureTypeSpec.builder().chance(0.005).spacing(0));
        Terrain land = new World().terrain();
        List<CandidatePlanner.Drawn> drawn = new ArrayList<>();
        for (int cx = 0; cx < 256; cx++) {
            for (int cz = 0; cz < 256; cz++) {
                CandidatePlanner.Drawn d = CandidatePlanner.Drawn.of(land, probe, cx, cz);
                if (d != null) {
                    drawn.add(d);
                }
            }
        }
        CandidatePlanner.Drawn a = null;
        CandidatePlanner.Drawn b = null;
        int gap = 0;
        for (CandidatePlanner.Drawn p : drawn) {
            for (CandidatePlanner.Drawn q : drawn) {
                int g = p.space.horizontalGap(q.space);
                if (a == null && p != q && g >= 1 && g <= 40 && alone(drawn, p, q) && alone(drawn, q, p)) {
                    a = p;
                    b = q;
                    gap = g;
                }
            }
        }
        assertNotNull(a, "the fixture has two candidates 1 to 40 columns apart and far from the others");
        // The same candidates (the type and chunk draw them), with the spacing their gap.
        StructureType type = hall(StructureTypeSpec.builder().chance(0.005).spacing(gap));
        for (boolean reverse : new boolean[] {false, true}) {
            List<int[]> areas = new ArrayList<>();
            for (int x = Math.min(a.originX, b.originX) - 4; x <= Math.max(a.originX, b.originX) + 4; x++) {
                for (int z = Math.min(a.originZ, b.originZ) - 4; z <= Math.max(a.originZ, b.originZ) + 4; z++) {
                    areas.add(new int[] {x, z});
                }
            }
            if (reverse) {
                Collections.reverse(areas);
            }
            World world = new World();
            PlacementLedger ledger = ledger();
            List<StructureType> types = Collections.singletonList(type);
            Set<String> anchors = new TreeSet<>();
            for (int[] area : areas) {
                for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), ledger, area[0], area[1], types)) {
                    if (o.placement != null) {
                        anchors.add(o.placement.anchorX() + " " + o.placement.anchorZ());
                    }
                }
            }
            String first = a.choice.anchorX + " " + a.choice.anchorZ;
            String second = b.choice.anchorX + " " + b.choice.anchorZ;
            assertTrue(anchors.contains(first) && anchors.contains(second),
                    "both candidates " + gap + " columns apart are approved (reverse " + reverse + "): " + anchors);
        }
    }

    /** True when no candidate but the other one comes within 40 columns of this one. */
    private static boolean alone(List<CandidatePlanner.Drawn> drawn, CandidatePlanner.Drawn one, CandidatePlanner.Drawn other) {
        for (CandidatePlanner.Drawn d : drawn) {
            if (d != one && d != other && d.space.horizontalGap(one.space) <= 40) {
                return false;
            }
        }
        return true;
    }

    @Test
    void skyStructuresAreTheSameFromEitherDirectionAndKeepTheirSettings() {
        List<StructureType> types = Collections.singletonList(crypt(16, StructureTypeSpec.builder().chance(0.5).spacing(20).sky(110, 200)));
        World world = new World();
        Set<String> anchors = new TreeSet<>();
        Set<Integer> heights = new TreeSet<>();
        for (Placement p : exploreUnderground(types, world, ledger(), false, true)) {
            assertEquals(StructureTypeSpec.PlacementMode.SKY, p.mode());
            assertEquals("lowest layer y 110 to 200, free distance 32", p.airText());
            assertTrue(p.foundation().isEmpty(), "no foundation");
            assertTrue(p.anchorY() >= 110 && p.anchorY() <= 200);
            anchors.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
            heights.add(p.anchorY());
        }
        assertTrue(anchors.size() > 3 && heights.size() > 3, anchors.toString());
        Set<String> backward = new TreeSet<>();
        for (Placement p : exploreUnderground(types, new World(), ledger(), true, true)) {
            backward.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        }
        assertTrue(stats.rejections(RejectionReason.SPACING) > 0, "some candidates are outranked");
        assertEquals(anchors, backward);
    }

    /** A square harbor whose front is the north side. */
    private static StructureType harbor(String name, int side, StructureTypeSpec.Builder spec) {
        ResourceLocation id = new ResourceLocation("test:" + name);
        Template floor = floor(side);
        Template marked = new Template(id, side, 3, side, floor.blocks(), Declarations.none().withFront(2));
        return new StructureType(id, spec.template(id).build(), Collections.singletonList(marked), EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
    }

    /** Wide bays with a shore on every side. */
    private static boolean sea(int x, int z) {
        return Math.sin(x / 21.0) + Math.sin(z / 23.0) > 0;
    }

    /** Two kinds of inns with a slope and no spacing, on steps of one block: the slope of one never lies over the other. */
    @Test
    void slopesAreTheSameFromEitherDirectionAndNeverLieOverAnotherStructure() {
        List<Set<String>> found = new ArrayList<>();
        for (boolean reverse : new boolean[] {false, true}) {
            List<StructureType> types = new ArrayList<>();
            for (int side : new int[] {20, 28}) {
                ResourceLocation id = new ResourceLocation("test:inn" + side);
                Template inn = new Template(id, side, 3, side, floor(side).blocks(), Declarations.none());
                types.add(new StructureType(id, StructureTypeSpec.builder().chance(0.4).spacing(0).maxGroundVariation(5).foundationDepth(8).softSlope().template(id).build(),
                        Collections.singletonList(inn), EnumSet.allOf(Rotation.class), Collections.<String>emptyList()));
            }
            World world = new World();
            world.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 70, (x, y, z) -> y <= 62 + Math.floorMod(((cx << 4) + x) / 7, 4) ? null : ChunkSummary.Kind.OPEN);
            Set<String> anchors = new TreeSet<>();
            List<Placement> all = exploreUnderground(types, world, ledger(), reverse, false);
            for (Placement p : all) {
                anchors.add(p.structureType() + " " + p.anchorX() + " " + p.anchorZ() + " " + p.libraryRotation());
                assertTrue(p.slope() > 0);
                for (Placement q : all) {
                    assertTrue(p == q || !p.terrainChangeSpace().sharesColumnsWith(q.structureSpace()), "a slope over another structure");
                }
            }
            assertTrue(anchors.size() > 5, anchors.toString());
            found.add(anchors);
            // On flat land each area is populated as the world does it: no slope may be decided after its first area.
            World flat = new World();
            flat.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 70, (x, y, z) -> y <= 64 ? null : ChunkSummary.Kind.OPEN);
            assertTrue(exploreUnderground(types, flat, ledger(), reverse, true).size() > 5);
        }
        assertEquals(found.get(0), found.get(1));
    }

    @Test
    void coastsAreTheSameFromEitherDirectionAndTwoTypesNeverMeet() {
        List<StructureType> types = Arrays.asList(harbor("small", 20, StructureTypeSpec.builder().chance(1).spacing(0).coast()),
                harbor("wide", 28, StructureTypeSpec.builder().chance(1).spacing(0).coast()));
        List<Set<String>> found = new ArrayList<>();
        for (boolean reverse : new boolean[] {false, true}) {
            World world = new World();
            world.kind = (x, z) -> sea(x, z) ? "OCEAN" : "BEACH";
            world.previewAll = (cx, cz) -> ChunkSummaryTest.chunk(cx, cz, 63, (x, y, z) -> !sea((cx << 4) + x, (cz << 4) + z) || y < 57 ? null
                    : y <= 62 ? ChunkSummary.Kind.WATER : ChunkSummary.Kind.OPEN);
            Set<String> anchors = new TreeSet<>();
            Set<Integer> fronts = new TreeSet<>();
            Set<String> ids = new TreeSet<>();
            // A chunk that this test world marks populated turns into flat land, so none is.
            List<Placement> all = exploreUnderground(types, world, ledger(), reverse, false);
            for (Placement p : all) {
                int front = harbor("small", 20, StructureTypeSpec.builder().coast()).templates().get(0).view(p.libraryRotation()).front();
                Box space = p.structureSpace().bounds();
                int third = space.sizeX() / 3;
                int wet = 0;
                for (int along = 0; along < space.sizeX(); along++) {
                    for (int deep = 0; deep < third; deep++) {
                        wet += sea(front == 1 ? space.minX() + deep : front == 3 ? space.maxX() - deep : space.minX() + along,
                                front == 2 ? space.minZ() + deep : front == 0 ? space.maxZ() - deep : space.minZ() + along) ? 1 : 0;
                    }
                }
                assertTrue(wet * 100 >= third * space.sizeX() * 70, p.structureType() + " " + space + " front " + front + ": " + wet);
                fronts.add(front);
                ids.add(p.structureType().toString());
                anchors.add(p.structureType() + " " + p.anchorX() + " " + p.anchorZ() + " " + p.libraryRotation());
                for (Placement q : all) {
                    assertTrue(p == q || !p.structureSpace().sharesColumnsWith(q.structureSpace()), "two harbors over one column");
                }
            }
            assertTrue(anchors.size() > 5 && fronts.size() > 1 && ids.size() == 2, anchors.toString());
            found.add(anchors);
        }
        assertEquals(found.get(0), found.get(1));
    }

    @Test
    void aCoastIsDecidedWhereAnyOfItsTurnsMayStand() {
        List<TemplateBlock> corners = Arrays.asList(new TemplateBlock(0, 0, 0, Blocks.STONEBRICK.getDefaultState(), null, false),
                new TemplateBlock(39, 0, 19, Blocks.STONEBRICK.getDefaultState(), null, false));
        Declarations space = new Declarations(0, VolumeSet.of(Box.between(0, 0, 0, 39, 2, 19)), Collections.emptyList(), Collections.emptyList(), VolumeSet.empty(),
                VolumeSet.empty(), VolumeSet.empty()).withFront(2);
        Template file = new Template(HALL, 40, 3, 20, TemplateBlocks.of(corners), space);
        StructureType type = new StructureType(HALL, StructureTypeSpec.builder().chance(1).coast().template(HALL).build(), Collections.singletonList(file),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
        Set<String> orders = new TreeSet<>();
        for (int chunk = 0; chunk < 40; chunk++) {
            CandidatePlanner.Drawn d = CandidatePlanner.Drawn.of(new World(), type, chunk, 3);
            assertEquals(40, d.decidingColumns.sizeX());
            assertEquals(40, d.decidingColumns.sizeZ());
            assertEquals(4, d.spot.turns.size());
            StringBuilder order = new StringBuilder();
            for (SiteMode.Spot turn : d.spot.turns) {
                assertEquals(d.decidingColumns.minX(), turn.extent.minX());
                assertEquals(d.decidingColumns.minZ(), turn.extent.minZ());
                order.append(turn.rotation).append(' ');
            }
            orders.add(order.toString());
        }
        assertTrue(orders.size() > 8, orders.toString());
    }

    @Test
    void aSkyStructureStaysAwayFromTheWorldSpawn() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).sky(110, 200));
        World land = new World();
        land.spawn = new int[] {100, 90};
        Set<String> near = new TreeSet<>();
        int far = 0;
        for (Placement p : exploreUnderground(Collections.singletonList(type), land, ledger(), false, true)) {
            Box space = p.structureSpace().bounds();
            int gap = Math.max(Math.max(space.minX() - 100, 100 - space.maxX()), Math.max(space.minZ() - 90, 90 - space.maxZ()));
            if (gap <= 32) {
                near.add(space.toString());
            }
            far++;
        }
        assertEquals(Collections.emptySet(), near, "none within 32 columns");
        assertTrue(far > 0 && stats.rejections(RejectionReason.SPAWN) > 0);
        long before = stats.rejections(RejectionReason.SPAWN);
        World searching = new World();
        searching.spawn = null;
        assertTrue(exploreUnderground(Collections.singletonList(type), searching, ledger(), false, true).isEmpty(), "none while the game searches for the spawn");
        assertTrue(stats.rejections(RejectionReason.SPAWN) > before);
        // The ground and the rock do not ask for the spawn.
        World again = new World();
        again.spawn = null;
        assertFalse(exploreUnderground(Collections.singletonList(crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).underground(10, 40))),
                again, ledger(), false, true).isEmpty());
    }

    @Test
    void aSkyRivalThatIsRefusedAtTheSpawnRejectsNothing() {
        ResourceLocation other = new ResourceLocation("test:crypt_b");
        StructureType own = crypt(16, StructureTypeSpec.builder().chance(0.4).spacing(0).underground(10, 40));
        StructureType rival = crypt(other, 16, StructureTypeSpec.builder().chance(1).spacing(40).sky(110, 200));
        Set<String> alone = anchorsOf(own, Collections.singletonList(own));
        assertTrue(anchorsOf(own, java.util.Arrays.asList(own, rival)).size() < alone.size(), "control: the rival wins some spots");
        World searching = new World();
        searching.spawn = null;
        assertEquals(alone, anchorsOf(own, java.util.Arrays.asList(own, rival), searching));
    }

    @Test
    void aSkyRequestIsBuiltAtTheWorldSpawnAndRefusedOverAVillage() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).sky(100, 100));
        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
        land.spawn = new int[] {8, 8};
        assertNotNull(planner.evaluateRequest(land, CandidatePlannerTest.LAND, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE, "a").placement);
        Box house = Box.between(17, 64, 0, 25, 70, 8);
        Box counted = VanillaStructureIndex.counted("Monument", "OMB", house, 255);
        land.vanilla.add(new VanillaStructureIndex.Piece("Monument", "OMB", house, counted, counted, VanillaStructureIndex.above("Monument", counted, 255)));
        CandidatePlanner.Outcome o = planner.evaluateRequest(land, CandidatePlannerTest.LAND, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE, "a");
        assertEquals(RejectionReason.VANILLA, o.reason, "a monument far below, one column beside it");
        assertTrue(o.detail.contains("counted in the sky"), o.detail);
    }

    @Test
    void aSkyPartIsWrittenOnlyWhileItsColumnsKeepTheFreeDistance() {
        StructureType type = crypt(16, StructureTypeSpec.builder().chance(1).spacing(0).sky(100, 100));
        Placement p = planner.evaluateRequest(new Ground(64), CandidatePlannerTest.LAND, LedgerTestAccess.ledgerForRequests(0), type, 0, 0,
                Rotation.NONE, "a").placement;
        assertNotNull(p, "a request on finished land");
        assertEquals(100, p.anchorY());
        Part part = null;
        for (Part each : p.parts()) {
            if (each.area().contains(8, 100, 8)) {
                part = each;
            }
        }
        assertNotNull(part);
        Template template = type.templates().get(0);
        Ground land = new Ground(64);
        assertNull(PartBuilder.check(land, ledger(), p, part, type, template, part.area()).reason);
        land.hill = new int[] {9, 67, 9};
        assertNull(PartBuilder.check(land, ledger(), p, part, type, template, part.area()).reason, "32 blocks are still free");
        land.hill = new int[] {9, 68, 9};
        PartBuilder.Check grown = PartBuilder.check(land, ledger(), p, part, type, template, part.area());
        assertEquals("ground changed", grown.reason);
        assertTrue(grown.detail.contains("9 9 reaches y 68"), grown.detail);
        land.hill = new int[] {40, 90, 40};
        assertNull(PartBuilder.check(land, ledger(), p, part, type, template, part.area()).reason, "land beside the part does not count");
    }

    @Test
    void aRivalThatMayNotStandInItsDimensionOrBiomeRejectsNothing() {
        ResourceLocation other = new ResourceLocation("test:crypt_b");
        StructureType own = crypt(16, StructureTypeSpec.builder().chance(0.4).spacing(0).sky(110, 200));
        Set<String> alone = anchorsOf(own, Collections.singletonList(own));
        Set<String> rivalled = anchorsOf(own, java.util.Arrays.asList(own, crypt(other, 16,
                StructureTypeSpec.builder().chance(1).spacing(40).sky(110, 200))));
        assertTrue(rivalled.size() < alone.size(), "control: a rival that may stand there wins some spots");
        assertEquals(alone, anchorsOf(own, java.util.Arrays.asList(own, crypt(other, 16,
                StructureTypeSpec.builder().chance(1).spacing(40).sky(110, 200).allowBiomes(new ResourceLocation("minecraft:desert"))))));
        assertEquals(alone, anchorsOf(own, java.util.Arrays.asList(own, crypt(other, 16,
                StructureTypeSpec.builder().chance(1).spacing(40).sky(110, 200).allowDimensions(7)))));
    }

    /** The anchors of one type's placements when all these types explore the same land. */
    private Set<String> anchorsOf(StructureType one, List<StructureType> types) {
        return anchorsOf(one, types, new World());
    }

    private Set<String> anchorsOf(StructureType one, List<StructureType> types, World world) {
        Set<String> anchors = new TreeSet<>();
        for (Placement p : exploreUnderground(types, world, ledger(), false, true)) {
            if (p.structureType().equals(one.id())) {
                anchors.add(p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
            }
        }
        return anchors;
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
                // The detail names the rule the two would break where they would stand.
                named |= o.detail.matches(".* ranks higher, could stand there and the two cannot both be reserved \\((reserved|access|spacing)\\)");
            }
        }
        assertTrue(named, "an outranked candidate names the one above it and the rule between them");
    }

    @Test
    void anOutrankedCandidateNamesItsRivalAndTheRuleTheTwoWouldBreak() {
        // Halls 48 wide of two types with spacing 0 on flat ground: candidates of nearby chunks
        // overlap where they would stand, so the only rule between two of them is "reserved".
        StructureType hall = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        StructureType other = new StructureType(new ResourceLocation("test:hall_b"), StructureTypeSpec.builder().chance(1).spacing(0)
                .template(HALL).build(), Collections.singletonList(floor(48)), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        List<StructureType> types = Arrays.asList(hall, other);
        PlanTerrain terrain = new World().terrain();
        // The candidates the call decides, in its order: per type, by chunk x then z, those whose
        // deciding columns meet the area.
        int min = Box.populationAreaMin(5);
        Box area = Box.between(min, 0, min, min + Box.POPULATION_AREA_SIZE - 1, 0, min + Box.POPULATION_AREA_SIZE - 1);
        List<CandidatePlanner.Drawn> decided = new ArrayList<>();
        for (StructureType type : types) {
            int reach = (type.largestSide() + Box.POPULATION_AREA_SIZE - 2) / Box.POPULATION_AREA_SIZE;
            for (int ox = 5 - reach; ox <= 5; ox++) {
                for (int oz = 5 - reach; oz <= 5; oz++) {
                    CandidatePlanner.Drawn d = CandidatePlanner.Drawn.of(terrain, type, ox, oz);
                    if (d != null && d.decidingColumns.withinColumns(area) != null) {
                        decided.add(d);
                    }
                }
            }
        }
        List<CandidatePlanner.Outcome> outcomes = planner.decideIn(terrain, ledger(), 5, 5, types);
        assertEquals(decided.size(), outcomes.size(), "one outcome per candidate, in the same order");
        Pattern named = Pattern.compile("the candidate of (\\S+) made by chunk (-?\\d+) (-?\\d+) ranks higher, could stand there and the two"
                + " cannot both be reserved \\((\\w+)\\)");
        int outranked = 0;
        boolean acrossTypes = false;
        for (int i = 0; i < outcomes.size(); i++) {
            CandidatePlanner.Outcome o = outcomes.get(i);
            if (o.reason != RejectionReason.SPACING || o.detail == null) {
                continue;
            }
            Matcher m = named.matcher(o.detail);
            assertTrue(m.matches(), o.detail);
            CandidatePlanner.Drawn own = decided.get(i);
            StructureType namedType = m.group(1).equals(hall.id().toString()) ? hall : other;
            assertTrue(m.group(1).equals(namedType.id().toString()), o.detail);
            int x = Integer.parseInt(m.group(2));
            int z = Integer.parseInt(m.group(3));
            assertFalse(namedType == own.type && x == own.originX && z == own.originZ, "it names another candidate: " + o.detail);
            CandidatePlanner.Drawn rival = CandidatePlanner.Drawn.of(terrain, namedType, x, z);
            assertTrue(rival != null && rival.outranks(own), "it names one that ranks higher: " + o.detail);
            assertEquals(RejectionReason.RESERVED.displayName(), m.group(4), o.detail);
            acrossTypes |= namedType != own.type;
            outranked++;
        }
        assertTrue(outranked > 0, "some candidate is outranked");
        assertTrue(acrossTypes, "some candidate is outranked by one of the other type");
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
        List<TemplateBlock> blocks = com.google.common.collect.Lists.newArrayList(type.templates().get(0).blocks());
        Template template = new Template(HALL, 48, 3, 48, TemplateBlocks.of(blocks), new Declarations(0, com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty(),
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
            List<String> order = new ArrayList<>();
            PartBuilder.writePart(p, template, foundation, area, new PartBuilder.Writes() {
                @Override
                public void clearSpaces(List<Box> boxes, Box columns) {
                    order.add("clear");
                    assertEquals(area, columns, "cut trees are taken away inside the part's own area");
                    for (Box box : boxes) {
                        assertTrue(box.withinColumns(area).equals(box), "a cleared box lies inside its area: " + box);
                        for (int x = box.minX(); x <= box.maxX(); x++) {
                            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                                cleared.merge(x + " " + z, 1, Integer::sum);
                            }
                        }
                    }
                }

                @Override
                public void fill(Foundation.Fill fill) {
                    order.add("fill");
                    assertTrue(fill.box.minX() >= area.minX() && fill.box.minX() <= area.maxX() && fill.box.minZ() >= area.minZ()
                            && fill.box.minZ() <= area.maxZ(), "a foundation stretch lies inside its area");
                    filled.merge(fill.box.minX() + " " + fill.box.minZ(), 1, Integer::sum);
                }

                @Override
                public void add(Box column, net.minecraft.block.state.IBlockState state) {
                    throw new AssertionError("no island");
                }

                @Override
                public void block(TemplateBlock block, com.mahghuuuls.structureabstractions.geometry.TemplateTransform t) {
                    order.add("block");
                    int x = t.worldX(block.x(), block.z());
                    int z = t.worldZ(block.x(), block.z());
                    assertTrue(x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ(), "a block lies inside its area");
                    written.merge(x + " " + t.worldY(block.y()) + " " + z, 1, Integer::sum);
                }
            });
            int clear = order.indexOf("clear");
            assertTrue(clear >= 0 && clear == order.lastIndexOf("clear"), "the clear spaces and what they cut are one step per part");
            assertTrue(order.indexOf("fill") < 0 || order.indexOf("fill") > clear, "before the foundation: " + order);
            // The template's own blocks come after the cut-tree step, so it cannot take a template log or leaf away.
            assertTrue(order.contains("block") && order.indexOf("block") > clear, "before the template blocks: " + order);
        }
        assertEquals(48 * 48, written.size(), "every template block is written");
        assertTrue(written.values().stream().allMatch(n -> n == 1), "and each once");
        assertEquals(48 * 48, filled.size(), "every foundation stretch is filled");
        assertTrue(filled.values().stream().allMatch(n -> n == 1), "and each once");
        assertEquals(48 * 48, cleared.size(), "every cleared column is cleared");
        assertTrue(cleared.values().stream().allMatch(n -> n == 1), "and each once");
    }

    @Test
    void theBlocksBesideAPartNotBuiltYetAreKnownForEveryPart() {
        StructureType type = hall(StructureTypeSpec.builder().chance(1).spacing(0));
        PlacementLedger ledger = ledger();
        Placement p = planned(type, ledger);
        Template template = type.templates().get(0);
        com.mahghuuuls.structureabstractions.geometry.TemplateTransform t = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        java.util.Set<String> built = new HashSet<>();
        int own = 0;
        int others = 0;
        for (Part part : p.parts()) {
            Box area = part.area();
            for (int x = area.minX(); x <= area.maxX(); x++) {
                for (int z = area.minZ(); z <= area.maxZ(); z++) {
                    built.add(x + " " + z);
                }
            }
            java.util.Set<String> expected = new java.util.TreeSet<>();
            for (TemplateBlock b : template.blocks()) {
                int x = t.worldX(b.x(), b.z());
                int z = t.worldZ(b.x(), b.z());
                boolean near = x >= area.minX() - 8 && x <= area.maxX() + 8 && z >= area.minZ() - 8 && z <= area.maxZ() + 8;
                boolean inside = x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ();
                boolean open = false;
                for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + side[0];
                    int nz = z + side[1];
                    open |= !inside && nx >= area.minX() && nx <= area.maxX() && nz >= area.minZ() && nz <= area.maxZ();
                    open |= !built.contains(nx + " " + nz)
                            && p.part(Box.populationAreaChunk(x + side[0]), Box.populationAreaChunk(z + side[1])) != null;
                }
                if (near && open && built.contains(x + " " + z)) {
                    expected.add(x + " " + z);
                    own += inside ? 1 : 0;
                    others += inside ? 0 : 1;
                }
            }
            java.util.Set<String> found = new java.util.TreeSet<>();
            for (TemplateBlock b : OpenEdges.of(p, template, area)) {
                found.add(t.worldX(b.x(), b.z()) + " " + t.worldZ(b.x(), b.z()));
            }
            assertEquals(expected, found, "part " + part.chunkX() + " " + part.chunkZ());
            ledger.setPartState(p, part, PartState.BUILT);
        }
        assertTrue(own > 50 && others > 5, "both kinds were met: " + own + " " + others);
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
        assertEquals(Box.between(8, 60, 10, 20, 70, 23), Box.between(0, 60, 10, 20, 70, 40).withinColumns(area));
        assertNull(Box.between(24, 60, 10, 30, 70, 20).withinColumns(area));
    }
}
