package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.AccessVolume;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;

class CandidatePlannerTest {

    private static final ResourceLocation PLAINS = new ResourceLocation("minecraft:plains");
    private static final ResourceLocation DESERT = new ResourceLocation("minecraft:desert");

    private final GenerationStats stats = new GenerationStats();
    private final List<String> logLines = new ArrayList<>();
    private final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
        @Override
        public void info(String message) {
            logLines.add("INFO " + message);
        }

        @Override
        public void warn(String message) {
            logLines.add("WARN " + message);
        }

        @Override
        public void error(String message, Throwable cause) {
            logLines.add("ERROR " + message);
        }
    }, false);
    private final CandidatePlanner planner = new CandidatePlanner(stats, log, null, null);
    private long nextId = 1;

    /** Flat ground at 64 everywhere unless a column is overridden. */
    private static class FakeTerrain implements Terrain {
        int dimension;
        boolean sky = true;
        long seed = 1234;
        int height = 256;
        final Map<Long, Integer> ground = new HashMap<>();
        final Set<Long> liquid = new HashSet<>();
        final Map<Long, ResourceLocation> biomes = new HashMap<>();
        final Set<Long> oldChunks = new HashSet<>();
        final Set<Long> notReady = new HashSet<>();

        static long key(int x, int z) {
            return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        }

        @Override
        public int dimension() {
            return dimension;
        }

        @Override
        public boolean hasSkyLight() {
            return sky;
        }

        @Override
        public long seed() {
            return seed;
        }

        @Override
        public int buildHeight() {
            return height;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            if (liquid.contains(key(x, z))) {
                return LIQUID;
            }
            Integer g = ground.get(key(x, z));
            return g == null ? 64 : g;
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            return !oldChunks.contains(key(chunkX, chunkZ));
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return !notReady.contains(key(chunkX, chunkZ));
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            ResourceLocation b = biomes.get(key(x, z));
            return b == null ? PLAINS : b;
        }

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.singleton(biome(x, z).equals(PLAINS) ? "PLAINS" : "SANDY");
        }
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

    private static Template template() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        return new Template(new ResourceLocation("test:ruin"), 9, 4, 9, blocks, Declarations.none());
    }

    private static StructureType type(StructureTypeSpec.Builder spec) {
        return new StructureType(new ResourceLocation("test:ruin"), spec.build(), Collections.singletonList(template()),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
    }

    private static StructureTypeSpec.Builder always() {
        return StructureTypeSpec.builder().chance(1.0);
    }

    @Test
    void disabledTypesNeverReachTheLedger() {
        StructureType disabled = new StructureType(new ResourceLocation("test:broken"), always().build(), Collections.singletonList(template()),
                EnumSet.allOf(Rotation.class), Collections.singletonList("broken on purpose"));
        PlacementLedger ledger = ledger();
        for (int cx = -5; cx < 5; cx++) {
            assertFalse(planner.evaluate(new FakeTerrain(), ledger, cx, 0, disabled).candidate());
        }
        assertTrue(ledger.all().isEmpty());
        assertEquals(0, stats.eligibleChunks());
    }

    @Test
    void chanceDecidesWhetherThereIsACandidate() {
        assertFalse(planner.evaluate(new FakeTerrain(), ledger(), 0, 0, type(StructureTypeSpec.builder().chance(0))).candidate());
        assertTrue(planner.evaluate(new FakeTerrain(), ledger(), 0, 0, type(always())).candidate());
    }

    @Test
    void approvedPlacementsStayInsideThePopulationArea() {
        PlacementLedger ledger = ledger();
        for (int cx = -4; cx < 4; cx++) {
            for (int cz = -4; cz < 4; cz++) {
                CandidatePlanner.Outcome o = planner.evaluate(new FakeTerrain(), ledger, cx * 3, cz * 3, type(always()));
                assertNull(o.reason);
                Box b = o.placement.structureSpace().bounds();
                int areaX = cx * 3 * 16 + 8;
                int areaZ = cz * 3 * 16 + 8;
                assertTrue(b.minX() >= areaX && b.maxX() <= areaX + 15 && b.minZ() >= areaZ && b.maxZ() <= areaZ + 15, b.toString());
                assertEquals(64, o.placement.anchorY(), "ground layer 0 sits on the ground block");
            }
        }
    }

    @Test
    void terrainIndependentChoicesDoNotDependOnTerrainOrHistory() {
        FakeTerrain flat = new FakeTerrain();
        FakeTerrain bumpy = new FakeTerrain();
        for (int x = 0; x < 64; x++) {
            bumpy.ground.put(FakeTerrain.key(x, 40), 66);
        }
        CandidatePlanner.Outcome a = planner.evaluate(flat, ledger(), 2, 2, type(always()));
        CandidatePlanner.Outcome b = planner.evaluate(bumpy, ledger(), 2, 2, type(always()));
        assertEquals(a.placement.anchorX(), b.placement.anchorX());
        assertEquals(a.placement.anchorZ(), b.placement.anchorZ());
        assertEquals(a.placement.libraryRotation(), b.placement.libraryRotation());
        assertEquals(CandidatePlanner.seed(1, 2, 3, new ResourceLocation("a:b")), CandidatePlanner.seed(1, 2, 3, new ResourceLocation("a:b")));
        assertNotEquals(CandidatePlanner.seed(1, 2, 3, new ResourceLocation("a:b")), CandidatePlanner.seed(1, 3, 2, new ResourceLocation("a:b")));
        assertNotEquals(CandidatePlanner.seed(1, 2, 3, new ResourceLocation("a:b")), CandidatePlanner.seed(1, 2, 3, new ResourceLocation("a:c")));
    }

    /** Every column of chunk 0's population area. */
    private static void everywhere(java.util.function.BiConsumer<Integer, Integer> action) {
        for (int x = 8; x < 24; x++) {
            for (int z = 8; z < 24; z++) {
                action.accept(x, z);
            }
        }
    }

    @Test
    void checksRunInTheApprovedOrder() {
        // Dimension before everything that reads terrain.
        FakeTerrain nether = new FakeTerrain();
        nether.sky = false;
        everywhere((x, z) -> nether.liquid.add(FakeTerrain.key(x, z)));
        assertEquals(RejectionReason.DIMENSION, planner.evaluate(nether, ledger(), 0, 0, type(always())).reason);

        // Biome before liquid.
        FakeTerrain desertLake = new FakeTerrain();
        everywhere((x, z) -> {
            desertLake.biomes.put(FakeTerrain.key(x, z), DESERT);
            desertLake.liquid.add(FakeTerrain.key(x, z));
        });
        assertEquals(RejectionReason.BIOME, planner.evaluate(desertLake, ledger(), 0, 0, type(always().allowBiomeTypes("PLAINS"))).reason);

        // Old terrain after biome, before liquid: chunk 1,1 holds part of chunk 0's population area.
        FakeTerrain oldNeighbour = new FakeTerrain();
        oldNeighbour.oldChunks.add(FakeTerrain.key(1, 1));
        everywhere((x, z) -> oldNeighbour.liquid.add(FakeTerrain.key(x, z)));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(oldNeighbour, ledger(), 0, 0, type(always())).reason);
        FakeTerrain oldDesert = new FakeTerrain();
        oldDesert.oldChunks.add(FakeTerrain.key(1, 1));
        everywhere((x, z) -> oldDesert.biomes.put(FakeTerrain.key(x, z), DESERT));
        assertEquals(RejectionReason.BIOME, planner.evaluate(oldDesert, ledger(), 0, 0, type(always().allowBiomeTypes("PLAINS"))).reason);

        // Liquid before ground variation.
        FakeTerrain wetHill = new FakeTerrain();
        everywhere((x, z) -> wetHill.ground.put(FakeTerrain.key(x, z), 60 + (x % 9)));
        wetHill.liquid.add(FakeTerrain.key(15, 15));
        everywhere((x, z) -> wetHill.liquid.add(FakeTerrain.key(x, 15)));
        assertEquals(RejectionReason.LIQUID, planner.evaluate(wetHill, ledger(), 0, 0, type(always())).reason);

        // Ground variation: 3 blocks is too much by default, 2 is not.
        FakeTerrain step3 = new FakeTerrain();
        everywhere((x, z) -> step3.ground.put(FakeTerrain.key(x, z), x % 2 == 0 ? 64 : 67));
        assertEquals(RejectionReason.TERRAIN, planner.evaluate(step3, ledger(), 0, 0, type(always())).reason);
        FakeTerrain step2 = new FakeTerrain();
        everywhere((x, z) -> step2.ground.put(FakeTerrain.key(x, z), x % 2 == 0 ? 64 : 66));
        CandidatePlanner.Outcome ok = planner.evaluate(step2, ledger(), 0, 0, type(always()));
        assertNull(ok.reason);
        assertEquals(64, ok.placement.anchorY(), "anchored on the lowest ground block");

        // Too close to the top of the world.
        FakeTerrain high = new FakeTerrain();
        high.height = 66;
        assertEquals(RejectionReason.TERRAIN, planner.evaluate(high, ledger(), 0, 0, type(always())).reason);

        // The ledger's rules last.
        PlacementLedger taken = ledger();
        taken.reserve(new Candidate(new ResourceLocation("test:other"), new ResourceLocation("test:other"), 0, 8, 0, 8, Rotation.NONE,
                VolumeSet.of(Box.between(8, 0, 8, 23, 255, 23)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit.UNLIMITED));
        assertEquals(RejectionReason.RESERVED, planner.evaluate(new FakeTerrain(), taken, 0, 0, type(always())).reason);
    }

    @Test
    void everyChunkTheExtentTouchesMustBeNew() {
        CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), 0, 0, type(always()));
        Box b = probe.placement.structureSpace().bounds();
        int touched = 0;
        for (int cx = b.minX() >> 4; cx <= b.maxX() >> 4; cx++) {
            for (int cz = b.minZ() >> 4; cz <= b.maxZ() >> 4; cz++) {
                FakeTerrain oneOld = new FakeTerrain();
                oneOld.oldChunks.add(FakeTerrain.key(cx, cz));
                assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(oneOld, ledger(), 0, 0, type(always())).reason, cx + "," + cz);
                touched++;
            }
        }
        assertTrue(touched >= 2, "the population area straddles chunks, so the test reaches more than one chunk");
        FakeTerrain farOld = new FakeTerrain();
        farOld.oldChunks.add(FakeTerrain.key(5, 5));
        assertNull(planner.evaluate(farOld, ledger(), 0, 0, type(always())).reason, "an old chunk the extent does not touch does not matter");
    }

    /**
     * A 4 by 4 floor at template x 0..3, z 0..3, with an entrance route reaching east to x 12 along
     * z 0 and a clear box reaching south to z 12 along x 0..3. Only rotation NONE, so the route and
     * the clear box reach chunks the blocks do not.
     */
    private static StructureType reachingType() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        Declarations d = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                Collections.singletonList(new AccessVolume(Box.between(4, 1, 0, 12, 2, 0), VolumeSet.empty())),
                VolumeSet.of(Box.between(0, 1, 4, 3, 2, 12)), VolumeSet.empty(), VolumeSet.empty());
        Template t = new Template(new ResourceLocation("test:reaching"), 13, 3, 13, blocks, d);
        return new StructureType(new ResourceLocation("test:reaching"), always().build(), Collections.singletonList(t),
                EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
    }

    @Test
    void chunksReachedOnlyByAnEntranceRouteOrAClearSpaceMustBeNew() {
        StructureType reaching = reachingType();
        CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), 0, 0, reaching);
        assertNull(probe.reason);
        Box blocks = probe.placement.structureSpace().bounds();
        int blockChunkX = blocks.minX() >> 4;
        int blockChunkZ = blocks.minZ() >> 4;
        assertEquals(blockChunkX, blocks.maxX() >> 4, "the floor lies in one chunk column along x");
        assertEquals(blockChunkZ, blocks.maxZ() >> 4, "the floor lies in one chunk column along z");
        Box route = probe.placement.accessRoutes().get(0);
        Box clear = probe.placement.terrainChangeSpace().bounds();
        assertEquals(blockChunkX + 1, route.maxX() >> 4, "the route reaches the next chunk east");
        assertEquals(blockChunkZ + 1, clear.maxZ() >> 4, "the clear box reaches the next chunk south");

        FakeTerrain routeOld = new FakeTerrain();
        routeOld.oldChunks.add(FakeTerrain.key(blockChunkX + 1, blockChunkZ));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(routeOld, ledger(), 0, 0, reaching).reason, "route chunk");
        FakeTerrain clearOld = new FakeTerrain();
        clearOld.oldChunks.add(FakeTerrain.key(blockChunkX, blockChunkZ + 1));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(clearOld, ledger(), 0, 0, reaching).reason, "clear-space chunk");
    }

    @Test
    void aChunkReachedOnlyByAccessSupportMustBeNew() {
        // A 4 by 4 floor with an entrance route over the floor and a support block reaching east to
        // template x 12: only the support reaches the next chunk east.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        Declarations d = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                Collections.singletonList(new AccessVolume(Box.between(0, 1, 0, 3, 2, 0), VolumeSet.of(Box.between(12, 0, 0, 12, 0, 0)))),
                VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        StructureType supported = new StructureType(new ResourceLocation("test:supported"), always().build(),
                Collections.singletonList(new Template(new ResourceLocation("test:supported"), 13, 3, 4, blocks, d)),
                EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), 0, 0, supported);
        assertNull(probe.reason);
        Box floor = probe.placement.structureSpace().bounds();
        Box support = probe.placement.accessSupport().bounds();
        assertEquals((floor.maxX() >> 4) + 1, support.maxX() >> 4, "only the support reaches the next chunk east");
        assertTrue(probe.placement.accessRoutes().get(0).maxX() <= floor.maxX(), "the route stays over the floor");
        FakeTerrain supportOld = new FakeTerrain();
        supportOld.oldChunks.add(FakeTerrain.key(support.maxX() >> 4, support.minZ() >> 4));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(supportOld, ledger(), 0, 0, supported).reason);
    }

    @Test
    void oldPopulationAreaChunksOutsideTheExtentDoNotMatter() {
        // A 3 by 3 floor often fits in one chunk; then the population area's other chunks are
        // outside the extent and may be old.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        StructureType small = new StructureType(new ResourceLocation("test:small"), always().build(),
                Collections.singletonList(new Template(new ResourceLocation("test:small"), 3, 2, 3, blocks, Declarations.none())),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
        int checked = 0;
        for (int cx = 0; cx < 40; cx++) {
            CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), cx, 0, small);
            Box b = probe.placement.structureSpace().bounds();
            for (int ox = cx; ox <= cx + 1; ox++) {
                for (int oz = 0; oz <= 1; oz++) {
                    boolean underExtent = ox >= b.minX() >> 4 && ox <= b.maxX() >> 4 && oz >= b.minZ() >> 4 && oz <= b.maxZ() >> 4;
                    if (underExtent) {
                        continue;
                    }
                    FakeTerrain old = new FakeTerrain();
                    old.oldChunks.add(FakeTerrain.key(ox, oz));
                    assertNull(planner.evaluate(old, ledger(), cx, 0, small).reason, "chunk " + ox + "," + oz);
                    checked++;
                }
            }
        }
        assertTrue(checked > 0, "some anchors leave a population-area chunk outside the extent");
    }

    @Test
    void testPlacementSkipsOnlyTheChanceRoll() {
        StructureType never = type(StructureTypeSpec.builder().chance(0));
        PlacementLedger ledger = ledger();
        CandidatePlanner.Outcome o = planner.evaluateTest(new FakeTerrain(), ledger, never, 8, 8, Rotation.CLOCKWISE_90);
        assertNull(o.reason);
        assertNull(o.notAttempted);
        assertTrue(o.placement.test(), "recorded as a test");
        assertEquals(64, o.placement.anchorY(), "the height comes from the ground, as in generation");
        assertEquals(Rotation.CLOCKWISE_90, o.placement.libraryRotation());
        assertEquals(8, o.placement.anchorX());
        assertEquals(8, o.placement.anchorZ());
        assertEquals(0, stats.candidates(), "statistics count world generation only");
        assertEquals(Collections.singletonList(o.placement), new ArrayList<>(ledger.all()));

        FakeTerrain raised = new FakeTerrain();
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                raised.ground.put(FakeTerrain.key(x, z), 70);
            }
        }
        assertEquals(70, planner.evaluateTest(raised, ledger(), never, 8, 8, Rotation.NONE).placement.anchorY());
    }

    @Test
    void testPlacementWithoutARotationDrawsAnAllowedOneTheSameWayEachTime() {
        StructureType ruin = type(always());
        CandidatePlanner.Outcome a = planner.evaluateTest(new FakeTerrain(), ledger(), ruin, 8, 8, null);
        CandidatePlanner.Outcome b = planner.evaluateTest(new FakeTerrain(), ledger(), ruin, 8, 8, null);
        assertNull(a.reason);
        assertEquals(a.placement.libraryRotation(), b.placement.libraryRotation());
        EnumSet<Rotation> allowed = EnumSet.of(Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_270);
        StructureType two = new StructureType(new ResourceLocation("test:two"), always().build(), Collections.singletonList(template()),
                allowed, Collections.<String>emptyList());
        Set<Rotation> drawn = EnumSet.noneOf(Rotation.class);
        for (int x = 0; x < 640; x += 32) {
            drawn.add(planner.evaluateTest(new FakeTerrain(), ledger(), two, x, 8, null).placement.libraryRotation());
        }
        assertEquals(allowed, drawn, "only allowed rotations are drawn, and both of them");
    }

    @Test
    void testPlacementFollowsEveryOtherRuleAndRecordsNothingWhenRefused() {
        StructureType ruin = type(always().allowBiomeTypes("PLAINS"));
        PlacementLedger ledger = ledger();
        FakeTerrain nether = new FakeTerrain();
        nether.sky = false;
        assertEquals(RejectionReason.DIMENSION, planner.evaluateTest(nether, ledger, ruin, 8, 8, Rotation.NONE).reason);
        FakeTerrain desert = new FakeTerrain();
        desert.biomes.put(FakeTerrain.key(10, 10), DESERT);
        assertEquals(RejectionReason.BIOME, planner.evaluateTest(desert, ledger, ruin, 8, 8, Rotation.NONE).reason);
        FakeTerrain old = new FakeTerrain();
        old.oldChunks.add(FakeTerrain.key(1, 0));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluateTest(old, ledger, ruin, 8, 8, Rotation.NONE).reason,
                "the floor reaches x 16, in chunk 1");
        FakeTerrain lake = new FakeTerrain();
        lake.liquid.add(FakeTerrain.key(12, 12));
        assertEquals(RejectionReason.LIQUID, planner.evaluateTest(lake, ledger, ruin, 8, 8, Rotation.NONE).reason);
        FakeTerrain step = new FakeTerrain();
        step.ground.put(FakeTerrain.key(9, 9), 67);
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(step, ledger, ruin, 8, 8, Rotation.NONE).reason);
        FakeTerrain low = new FakeTerrain();
        low.height = 66;
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(low, ledger, ruin, 8, 8, Rotation.NONE).reason, "too close to the top");
        assertTrue(ledger.all().isEmpty(), "no refused test placement is recorded");

        assertNull(planner.evaluate(new FakeTerrain(), ledger, 0, 0, ruin).reason);
        Box b = ledger.all().iterator().next().structureSpace().bounds();
        CandidatePlanner.Outcome over = planner.evaluateTest(new FakeTerrain(), ledger, ruin, b.minX() + 2, b.minZ() + 2, Rotation.NONE);
        assertEquals(RejectionReason.RESERVED, over.reason, "over an existing reservation on even ground");
        assertEquals(1, ledger.all().size(), "nothing recorded");
    }

    @Test
    void testPlacementIsNotAttemptedForADisabledTypeAForbiddenRotationOrAChunkThatIsNotReady() {
        StructureType disabled = new StructureType(new ResourceLocation("test:broken"), always().build(), Collections.singletonList(template()),
                EnumSet.allOf(Rotation.class), Collections.singletonList("broken on purpose"));
        CandidatePlanner.Outcome o = planner.evaluateTest(new FakeTerrain(), ledger(), disabled, 8, 8, null);
        assertTrue(o.notAttempted.contains("disabled") && o.notAttempted.contains("broken on purpose"), o.notAttempted);
        assertNull(o.reason);

        StructureType northOnly = new StructureType(new ResourceLocation("test:north"), always().build(), Collections.singletonList(template()),
                EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        o = planner.evaluateTest(new FakeTerrain(), ledger(), northOnly, 8, 8, Rotation.CLOCKWISE_90);
        assertTrue(o.notAttempted.contains("rotation 90 (east) is not allowed") && o.notAttempted.endsWith("allowed: 0 (north)"), o.notAttempted);

        FakeTerrain edge = new FakeTerrain();
        edge.notReady.add(FakeTerrain.key(1, 0));
        PlacementLedger ledger = ledger();
        o = planner.evaluateTest(edge, ledger, type(always()), 8, 8, Rotation.NONE);
        assertTrue(o.notAttempted.contains("chunk 1, 0"), o.notAttempted);
        assertTrue(ledger.all().isEmpty());
        assertNull(planner.evaluateTest(edge, ledger(), type(always()), 0, 0, Rotation.NONE).notAttempted, "chunk 1 is not involved");
        FakeTerrain westUndecorated = new FakeTerrain();
        westUndecorated.notReady.add(FakeTerrain.key(-1, 0));
        assertTrue(planner.evaluateTest(westUndecorated, ledger, type(always()), 8, 8, Rotation.NONE).notAttempted.contains("chunk -1, 0"),
                "the decoration of the chunk to the west writes into x 8..14");
        FakeTerrain eastNeighbour = new FakeTerrain();
        eastNeighbour.notReady.add(FakeTerrain.key(1, 0));
        assertTrue(planner.evaluateTest(eastNeighbour, ledger, type(always()), 7, 0, Rotation.NONE).notAttempted.contains("chunk 1, 0"),
                "the floor ends at x 15, next to chunk 1");
        assertTrue(ledger.all().isEmpty());
    }

    @Test
    void aTestPlacementReservesSpaceForGeneration() {
        StructureType ruin = type(always());
        PlacementLedger ledger = ledger();
        CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), 0, 0, ruin);
        Box b = probe.placement.structureSpace().bounds();
        assertNull(planner.evaluateTest(new FakeTerrain(), ledger, ruin, b.minX(), b.minZ(), probe.placement.libraryRotation()).reason);
        assertEquals(RejectionReason.RESERVED, planner.evaluate(new FakeTerrain(), ledger, 0, 0, ruin).reason,
                "generation cannot take the test placement's space");
    }

    @Test
    void generationUsesOnlyAllowedRotationsAndAllOfThem() {
        StructureType northOnly = new StructureType(new ResourceLocation("test:north"), always().build(), Collections.singletonList(template()),
                EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        Set<Rotation> seen = EnumSet.noneOf(Rotation.class);
        Set<Rotation> seenAll = EnumSet.noneOf(Rotation.class);
        for (int cx = 0; cx < 30; cx++) {
            seen.add(planner.evaluate(new FakeTerrain(), ledger(), cx * 3, 0, northOnly).placement.libraryRotation());
            seenAll.add(planner.evaluate(new FakeTerrain(), ledger(), cx * 3, 0, type(always())).placement.libraryRotation());
        }
        assertEquals(EnumSet.of(Rotation.NONE), seen);
        assertEquals(EnumSet.allOf(Rotation.class), seenAll);
    }

    /**
     * A floor 9 wide (x) and 5 long (z) with an entrance route along its north edge, x 0..3,
     * standing on support blocks; all rotations allowed. Not square, so a turn that swaps X and Z
     * shows.
     */
    private static StructureType longType() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 5; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        Declarations d = new Declarations(0, VolumeSet.empty(), Collections.emptyList(),
                Collections.singletonList(new AccessVolume(Box.between(0, 1, 0, 3, 2, 0), VolumeSet.of(Box.between(0, 0, 0, 3, 0, 0)))),
                VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        return new StructureType(new ResourceLocation("test:long"), always().build(),
                Collections.singletonList(new Template(new ResourceLocation("test:long"), 9, 3, 5, blocks, d)),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
    }

    @Test
    void eachRotationRecordsItsOwnTurnedSpaces() {
        StructureType lng = longType();
        // Anchor 8, 8 on flat ground at 64; expected boxes worked out by hand from the rotation rule.
        Object[][] cases = {
                {Rotation.NONE, Box.between(8, 64, 8, 16, 64, 12), Box.between(8, 65, 8, 11, 66, 8), Box.between(8, 64, 8, 11, 64, 8)},
                {Rotation.CLOCKWISE_90, Box.between(8, 64, 8, 12, 64, 16), Box.between(12, 65, 8, 12, 66, 11), Box.between(12, 64, 8, 12, 64, 11)},
                {Rotation.CLOCKWISE_180, Box.between(8, 64, 8, 16, 64, 12), Box.between(13, 65, 12, 16, 66, 12), Box.between(13, 64, 12, 16, 64, 12)},
                {Rotation.CLOCKWISE_270, Box.between(8, 64, 8, 12, 64, 16), Box.between(8, 65, 13, 8, 66, 16), Box.between(8, 64, 13, 8, 64, 16)},
        };
        for (Object[] c : cases) {
            CandidatePlanner.Outcome o = planner.evaluateTest(new FakeTerrain(), ledger(), lng, 8, 8, (Rotation) c[0]);
            assertNull(o.reason, c[0].toString());
            assertEquals(VolumeSet.of((Box) c[1]), o.placement.structureSpace(), c[0] + " structure space");
            assertEquals(Collections.singletonList((Box) c[2]), o.placement.accessRoutes(), c[0] + " route");
            assertEquals(VolumeSet.of((Box) c[3]), o.placement.accessSupport(), c[0] + " support");
        }
    }

    @Test
    void turnedNonSquarePlacementsStayInsideThePopulationArea() {
        StructureType lng = longType();
        Set<Rotation> seen = EnumSet.noneOf(Rotation.class);
        for (int cx = 0; cx < 40; cx++) {
            CandidatePlanner.Outcome o = planner.evaluate(new FakeTerrain(), ledger(), cx * 3, 0, lng);
            assertNull(o.reason);
            seen.add(o.placement.libraryRotation());
            Box b = o.placement.structureSpace().bounds().union(o.placement.accessSupport().bounds());
            int areaX = cx * 3 * 16 + 8;
            assertTrue(b.minX() >= areaX && b.maxX() <= areaX + 15 && b.minZ() >= 8 && b.maxZ() <= 23, o.placement.libraryRotation() + " " + b);
        }
        assertEquals(EnumSet.allOf(Rotation.class), seen, "every rotation was reached");
    }

    @Test
    void anchorScopeChecksTheAnchorColumnOnly() {
        CandidatePlanner.Outcome probe = planner.evaluate(new FakeTerrain(), ledger(), 0, 0, type(always()));
        int ax = probe.placement.anchorX();
        int az = probe.placement.anchorZ();

        FakeTerrain desertAnchor = new FakeTerrain();
        desertAnchor.biomes.put(FakeTerrain.key(ax, az), DESERT);
        assertEquals(RejectionReason.BIOME, planner.evaluate(desertAnchor, ledger(), 0, 0,
                type(always().biomeCheck(StructureTypeSpec.BiomeCheck.ANCHOR).denyBiomes(DESERT))).reason);

        FakeTerrain desertCorner = new FakeTerrain();
        desertCorner.biomes.put(FakeTerrain.key(ax + 8, az + 8), DESERT);
        assertNull(planner.evaluate(desertCorner, ledger(), 0, 0,
                type(always().biomeCheck(StructureTypeSpec.BiomeCheck.ANCHOR).denyBiomes(DESERT))).reason);
        assertEquals(RejectionReason.BIOME, planner.evaluate(desertCorner, ledger(), 0, 0, type(always().denyBiomes(DESERT))).reason,
                "footprint scope checks every column");
    }

    @Test
    void withDetailedLoggingOffNoCandidateIsLogged() {
        PlacementLedger ledger = ledger();
        for (int cx = -6; cx < 6; cx++) {
            for (int cz = -6; cz < 6; cz++) {
                planner.evaluate(new FakeTerrain(), ledger, cx, cz, type(StructureTypeSpec.builder().chance(0.5)));
            }
        }
        assertTrue(stats.candidates() > 0);
        assertTrue(logLines.isEmpty(), logLines.toString());
    }

    @Test
    void detailedLinesMatchTheStatisticsReasonByReason() {
        log.setDetailed(true);
        PlacementLedger ledger = ledger();
        FakeTerrain mixed = new FakeTerrain();
        for (int x = -200; x < 200; x += 3) {
            for (int z = -200; z < 200; z += 5) {
                mixed.ground.put(FakeTerrain.key(x, z), 70);
            }
        }
        for (int x = -96; x < -64; x++) {
            for (int z = -200; z < 200; z++) {
                mixed.liquid.add(FakeTerrain.key(x, z));
            }
        }
        for (int cx = -6; cx < 6; cx++) {
            for (int cz = -6; cz < 6; cz++) {
                planner.evaluate(mixed, ledger, cx, cz, type(StructureTypeSpec.builder().chance(0.5)));
            }
        }
        int reasonsReached = 0;
        for (RejectionReason r : RejectionReason.values()) {
            long lines = logLines.stream().filter(l -> l.endsWith("rejected: " + r.displayName())).count();
            assertEquals(stats.rejections(r), lines, r.displayName());
            if (lines > 0) {
                reasonsReached++;
            }
        }
        assertTrue(reasonsReached >= 2, "the fixture reaches at least two reasons");
        assertEquals(stats.approvals(), logLines.stream().filter(l -> l.contains(" approved: placement #")).count());
    }

    @Test
    void eachApprovalIsRememberedByDimensionAndIdAndRejectionsAreNot() {
        PlacementLedger overworld = ledger();
        PlacementLedger nether = new PlacementLedger(-1, new PlacementLedger.IdSource() {
            long next = 1000;

            @Override
            public long next() {
                return next++;
            }

            @Override
            public void keepAbove(long usedId) {
            }
        }, () -> {
        });
        FakeTerrain netherTerrain = new FakeTerrain();
        netherTerrain.dimension = -1;
        for (int cx = -4; cx < 4; cx++) {
            for (int cz = -4; cz < 4; cz++) {
                boolean inNether = cx < 0;
                FakeTerrain terrain = inNether ? netherTerrain : new FakeTerrain();
                PlacementLedger ledger = inNether ? nether : overworld;
                planner.evaluate(terrain, ledger, cx * 3, cz * 3, type(always()));
                // The same chunk again: refused, so nothing more is remembered.
                planner.evaluate(terrain, ledger, cx * 3, cz * 3, type(always()));
            }
        }
        assertEquals(64, stats.approvals());
        assertTrue(stats.totalRejections() > 0);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(0, -1)), stats.approvedThisRun().keySet());
        assertEquals(32, stats.approvedThisRun().get(0).size());
        assertEquals(32, stats.approvedThisRun().get(-1).size());
        for (Placement p : overworld.all()) {
            assertTrue(stats.approvedThisRun().get(0).contains(p.id()));
        }
        for (Placement p : nether.all()) {
            assertTrue(stats.approvedThisRun().get(-1).contains(p.id()));
        }
        stats.reset();
        assertTrue(stats.approvedThisRun().isEmpty(), "a new server run starts empty");
    }

    @Test
    void aCheckThatFailsUnexpectedlyIsCountedAndLoggedAsInvalid() {
        log.setDetailed(true);
        FakeTerrain broken = new FakeTerrain() {
            @Override
            public int groundHeight(int x, int z, boolean allowWater) {
                throw new IllegalStateException("broken terrain");
            }
        };
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> planner.evaluate(broken, ledger(), 0, 0, type(always())));
        assertEquals(1, stats.rejections(RejectionReason.INVALID));
        assertEquals(1, logLines.size());
        assertTrue(logLines.get(0).startsWith("INFO candidate chunk 0,0 type test:ruin template test:ruin rotation ")
                && logLines.get(0).endsWith(" rejected: invalid"), logLines.get(0));
    }

    @Test
    void theChoicesOfEachChunkAreTheSameInAnyExplorationOrder() {
        log.setDetailed(true);
        StructureType half = type(StructureTypeSpec.builder().chance(0.5));
        java.util.Map<String, String> forward = new java.util.HashMap<>();
        PlacementLedger first = ledger();
        for (int cx = -8; cx < 8; cx++) {
            planner.evaluate(new FakeTerrain(), first, cx, 3, half);
        }
        for (String l : logLines) {
            forward.put(l.substring(0, l.indexOf(" type ")), choices(l));
        }
        logLines.clear();
        java.util.Map<String, String> backward = new java.util.HashMap<>();
        PlacementLedger second = ledger();
        // The other way round, with a placement already in the way: outcomes may differ, choices may not.
        second.reserve(new com.mahghuuuls.structureabstractions.ledger.Candidate(new ResourceLocation("test:other"), new ResourceLocation("test:other"), 0,
                0, 60, 40, com.mahghuuuls.structureabstractions.geometry.Rotation.NONE,
                com.mahghuuuls.structureabstractions.geometry.VolumeSet.of(Box.ofSize(-128, 0, 56, 256, 200, 16)),
                com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty(), new ArrayList<Box>(),
                com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit.UNLIMITED));
        for (int cx = 7; cx >= -8; cx--) {
            planner.evaluate(new FakeTerrain(), second, cx, 3, half);
        }
        for (String l : logLines) {
            backward.put(l.substring(0, l.indexOf(" type ")), choices(l));
        }
        assertTrue(forward.size() >= 4, "the fixture reaches several candidates");
        assertEquals(forward, backward);
        assertTrue(logLines.stream().anyMatch(l -> l.endsWith("rejected: reserved")), "an outcome differs, with its reason");
    }

    /** The template, rotation and anchor part of a detailed candidate line. */
    private static String choices(String line) {
        int start = line.indexOf(" template ");
        int end = Math.max(line.indexOf(" rejected: "), line.indexOf(" approved: "));
        return line.substring(start, end);
    }

    @Test
    void theTypesOccurrenceLimitReachesTheLedgerWithItsScope() {
        com.mahghuuuls.structureabstractions.ledger.SaveLedger save = new com.mahghuuuls.structureabstractions.ledger.SaveLedger("counts");
        PlacementLedger overworld = new PlacementLedger(0, idsFrom(1), save, () -> { });
        PlacementLedger nether = new PlacementLedger(-1, idsFrom(1000), save, () -> { });
        FakeTerrain netherTerrain = new FakeTerrain();
        netherTerrain.dimension = -1;
        StructureType saveWide = new StructureType(new ResourceLocation("test:ruin"), always().allowDimensions(0, -1)
                .occurrenceLimit(1, StructureTypeSpec.LimitScope.SAVE).build(), Collections.singletonList(template()), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
        StructureType perDimension = new StructureType(new ResourceLocation("test:tower"), always().allowDimensions(0, -1)
                .occurrenceLimit(1, StructureTypeSpec.LimitScope.DIMENSION).build(), Collections.singletonList(template()), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
        assertNull(planner.evaluate(new FakeTerrain(), overworld, 0, 0, saveWide).reason);
        assertEquals(RejectionReason.LIMIT, planner.evaluate(netherTerrain, nether, 0, 0, saveWide).reason, "save-wide: one for the whole save");
        assertNull(planner.evaluate(new FakeTerrain(), overworld, 20, 20, perDimension).reason);
        assertNull(planner.evaluate(netherTerrain, nether, 20, 20, perDimension).reason, "per dimension: the nether has its own");
        assertEquals(RejectionReason.LIMIT, planner.evaluate(netherTerrain, nether, 40, 40, perDimension).reason);
        assertEquals(2, stats.rejections(RejectionReason.LIMIT));
    }

    private static PlacementLedger.IdSource idsFrom(long first) {
        return new PlacementLedger.IdSource() {
            long next = first;

            @Override
            public long next() {
                return next++;
            }

            @Override
            public void keepAbove(long usedId) {
                next = Math.max(next, usedId + 1);
            }
        };
    }

    @Test
    void everyCandidateIsApprovedOrRejectedOnce() {
        PlacementLedger ledger = ledger();
        FakeTerrain mixed = new FakeTerrain();
        for (int x = -200; x < 200; x += 3) {
            for (int z = -200; z < 200; z += 5) {
                mixed.ground.put(FakeTerrain.key(x, z), 70);
            }
        }
        for (int cx = -6; cx < 6; cx++) {
            for (int cz = -6; cz < 6; cz++) {
                planner.evaluate(mixed, ledger, cx, cz, type(StructureTypeSpec.builder().chance(0.5)));
            }
        }
        assertTrue(stats.candidates() > 0);
        assertEquals(stats.candidates(), stats.approvals() + stats.totalRejections());
        assertEquals(144, stats.eligibleChunks());
    }
}
