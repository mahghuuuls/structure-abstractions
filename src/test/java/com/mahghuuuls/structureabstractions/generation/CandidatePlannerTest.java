package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.AccessVolume;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.Marker;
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
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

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
    private final CandidatePlanner planner = new CandidatePlanner(stats, log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
    private long nextId = 1;

    /** Land no player has seen, with no block that has saved data. */
    static final RequestedLand LAND = land(Collections.<Long>emptySet(), null);

    /** Land with the given visited chunks and one block with saved data, or none. */
    static RequestedLand land(Set<Long> visited, int[] blockWithData) {
        return new RequestedLand() {
            @Override
            public boolean visited(int chunkX, int chunkZ) {
                return visited.contains(FakeTerrain.key(chunkX, chunkZ));
            }

            @Override
            public String blockWithData(VolumeSet space) {
                return blockWithData != null && space.contains(blockWithData[0], blockWithData[1], blockWithData[2]) ? "a chest" : null;
            }
        };
    }

    /** Flat ground at 64 everywhere unless a column is overridden. */
    static class FakeTerrain implements Terrain {
        int dimension;
        String dimensionType = "overworld";
        boolean sky = true;
        long seed = 1234;
        int height = 256;
        final Map<Long, Integer> ground = new HashMap<>();
        final Set<Long> liquid = new HashSet<>();
        final Map<Long, ResourceLocation> biomes = new HashMap<>();
        final Set<Long> oldChunks = new HashSet<>();
        final Set<Long> notReady = new HashSet<>();
        boolean decorating;
        boolean roofed;
        /** Air positions at or below a column's ground, such as a cave. */
        final Set<String> voids = new HashSet<>();
        /** Non-air positions above a column's ground that the ground rule passes over, such as tall grass. */
        final Set<String> plants = new HashSet<>();
        /** Tree wood in columns, from right above their ground up to this height. */
        final Map<Long, Integer> trunks = new HashMap<>();
        /** Cobblestone above or in place of a column's ground: ground to every rule, a boulder by its block. */
        final Set<String> stones = new HashSet<>();
        /** Water or lava at positions; at or below a column's ground they need an entry in {@link #voids} too. */
        final Map<String, OpenSpace.Cell> liquids = new HashMap<>();
        /** Vanilla structure pieces, as the index would return them. */
        final List<VanillaStructureIndex.Piece> vanilla = new ArrayList<>();
        /** The world spawn point, far away unless a test moves it; null while the game searches for it. */
        int[] spawn = {100000, 100000};

        static long key(int x, int z) {
            return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        }

        @Override
        public int dimension() {
            return dimension;
        }

        @Override
        public String dimensionType() {
            return dimensionType;
        }

        @Override
        public boolean roofed() {
            return roofed;
        }

        @Override
        public int usableHeight() {
            return height;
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
            int top = g == null ? 64 : g;
            for (int y = stones.isEmpty() ? top : 100; y > top; y--) {
                if (stones.contains(x + "," + y + "," + z)) {
                    return y;
                }
            }
            return top;
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            Integer g = ground.get(key(x, z));
            String at = x + "," + y + "," + z;
            return !plants.contains(at) && !stones.contains(at) && !liquids.containsKey(at) && (y > (g == null ? 64 : g) || voids.contains(at));
        }

        @Override
        public net.minecraft.block.state.IBlockState block(int x, int y, int z) {
            if (stones.contains(x + "," + y + "," + z)) {
                return net.minecraft.init.Blocks.COBBLESTONE.getDefaultState();
            }
            Integer top = trunks.get(key(x, z));
            return top != null && y <= top && y > groundHeight(x, z, true) ? net.minecraft.init.Blocks.LOG.getDefaultState() : null;
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            OpenSpace.Cell liquid = liquids.get(x + "," + y + "," + z);
            return liquid != null ? liquid : OpenSpace.Cell.of(undergroundKind(x, y, z), true);
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return isAir(x, y, z) || y < 0 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        }

        @Override
        public String readable(int chunkX, int chunkZ) {
            return null;
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            Integer g = ground.get(key(x, z));
            int top = g == null ? 64 : g;
            for (int at = y; at >= y - limit; at--) {
                if (stones.contains(x + "," + at + "," + z) || at <= top && !voids.contains(x + "," + at + "," + z)) {
                    return at;
                }
            }
            return NONE;
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            return !oldChunks.contains(key(chunkX, chunkZ));
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return !notReady.contains(key(chunkX, chunkZ));
        }

        final java.util.List<net.minecraft.util.math.ChunkPos> populating = new java.util.ArrayList<>();

        @Override
        public java.util.List<net.minecraft.util.math.ChunkPos> populating() {
            return populating;
        }

        @Override
        public boolean decorationRunning() {
            return decorating;
        }

        @Override
        public int highestSurface(int x, int z) {
            Integer g = ground.get(key(x, z));
            return g == null ? 64 : g;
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
            return readable(chunkX, chunkZ);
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

        @Override
        public int[] spawn() {
            return spawn;
        }

        /** Where the starts of vanilla structures were asked for, and what the answer is. */
        final List<Box> startsAsked = new ArrayList<>();
        String startsUnknown;

        @Override
        public String knowStarts(Box columns) {
            startsAsked.add(columns);
            return startsUnknown;
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, java.util.function.Function<VanillaStructureIndex.Piece, Box> form) {
            List<VanillaStructureIndex.Piece> out = new ArrayList<>();
            for (VanillaStructureIndex.Piece p : vanilla) {
                if (form.apply(p) != null && form.apply(p).intersects(area)) {
                    out.add(p);
                }
            }
            return out;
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
        return new Template(new ResourceLocation("test:ruin"), 9, 4, 9, TemplateBlocks.of(blocks), Declarations.none());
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
    void largeAndUndergroundTypesAreNotPlacedInOneStep() {
        List<TemplateBlock> blocks = new ArrayList<>();
        blocks.add(new TemplateBlock(0, 0, 0, null, null, false));
        blocks.add(new TemplateBlock(47, 0, 47, null, null, false));
        StructureType hall = new StructureType(new ResourceLocation("test:hall"), always().build(),
                Collections.singletonList(new Template(new ResourceLocation("test:hall"), 48, 4, 48, TemplateBlocks.of(blocks), Declarations.none())),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
        StructureType crypt = type(always().underground(10, 40));
        assertTrue(hall.large() && crypt.spec().placementMode() == StructureTypeSpec.PlacementMode.UNDERGROUND);
        PlacementLedger ledger = ledger();
        for (int cx = -3; cx < 3; cx++) {
            assertFalse(planner.evaluate(new FakeTerrain(), ledger, cx, 0, hall).candidate());
            assertFalse(planner.evaluate(new FakeTerrain(), ledger, cx, 0, crypt).candidate());
        }
        assertEquals(0, stats.eligibleChunks(), "they are planned once and built in parts instead");
        assertTrue(ledger.all().isEmpty());
        CandidatePlanner.Outcome underground = planner.evaluateTest(new FakeTerrain(), ledger, crypt, 8, 8, Rotation.NONE);
        assertNull(underground.notAttempted, "an underground type may be test placed");
        assertTrue(underground.placement != null && underground.placement.builtInParts() && underground.placement.test()
                && underground.placement.mode() == StructureTypeSpec.PlacementMode.UNDERGROUND, "recorded as an underground test built in parts");
        int highest = 40 - crypt.templates().get(0).sizeY() + 1;
        assertTrue(underground.placement.anchorY() >= 10 && underground.placement.anchorY() <= highest,
                "the whole crypt in its range: " + underground.placement.anchorY());
        // In a ledger of its own: the crypt's spacing would keep it away.
        CandidatePlanner.Outcome test = planner.evaluateTest(new FakeTerrain(), ledger(), hall, 8, 8, Rotation.NONE);
        assertNull(test.notAttempted, "a large type may be test placed");
        assertTrue(test.placement != null && test.placement.builtInParts() && test.placement.test(), "recorded as a test built in parts");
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
        assertEquals(Collections.emptyList(), stats.siteDecisionsReport(), "it never came to the site");

        // Biome before liquid.
        FakeTerrain desertLake = new FakeTerrain();
        everywhere((x, z) -> {
            desertLake.biomes.put(FakeTerrain.key(x, z), DESERT);
            desertLake.liquid.add(FakeTerrain.key(x, z));
        });
        assertEquals(RejectionReason.BIOME, planner.evaluate(desertLake, ledger(), 0, 0, type(always().allowBiomeTypes("PLAINS"))).reason);

        // Below a roof, a chunk beside it that is still being populated; one too far away does not matter.
        FakeTerrain unfinished = new FakeTerrain();
        unfinished.roofed = true;
        unfinished.populating.add(new net.minecraft.util.math.ChunkPos(1, 0));
        assertEquals(RejectionReason.OLD_TERRAIN, planner.evaluate(unfinished, ledger(), 0, 0, type(always())).reason);
        unfinished.populating.set(0, new net.minecraft.util.math.ChunkPos(2, 0));
        assertNotNull(planner.evaluate(unfinished, ledger(), 0, 0, type(always())).placement);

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
        assertEquals(66, ok.placement.anchorY(), "the ground layer sits on the highest ground block");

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
        Template t = new Template(new ResourceLocation("test:reaching"), 13, 3, 13, TemplateBlocks.of(blocks), d);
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
                Collections.singletonList(new Template(new ResourceLocation("test:supported"), 13, 3, 4, TemplateBlocks.of(blocks), d)),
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
                Collections.singletonList(new Template(new ResourceLocation("test:small"), 3, 2, 3, TemplateBlocks.of(blocks), Declarations.none())),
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
    void aPlacementRemembersThatItsDimensionHasNoSkyLightAndItsSiteIsCounted() {
        FakeTerrain dark = new FakeTerrain();
        dark.sky = false;
        dark.dimensionType = "cavern";
        PlacementLedger ledger = ledger();
        assertEquals(RejectionReason.DIMENSION, planner.evaluate(dark, ledger, 0, 0, type(always().allowDimensionTypes("Cavern"))).reason, "capital letters count");
        CandidatePlanner.Outcome outcome = planner.evaluate(dark, ledger, 0, 0, type(always().allowDimensionTypes("cavern")));
        assertNotNull(outcome.placement);
        assertEquals(8, LedgerTestAccess.write(ledger).getInteger("format"));
        assertEquals(1, stats.siteDecisionsReport().size());
        assertTrue(stats.siteDecisionsReport().get(0).startsWith("test:ruin: 1 decisions read the site, 1 approved"), stats.siteDecisionsReport().toString());
        PlacementLedger light = ledger();
        assertNotNull(planner.evaluate(new FakeTerrain(), light, 0, 0, type(always())).placement);
        assertEquals(6, LedgerTestAccess.write(light).getInteger("format"));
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
    void aRequestFollowsTheRulesAndIsCountedAndKeepsItsKeyTurnedMarkersAndReach() {
        List<TemplateBlock> blocks = new ArrayList<>();
        blocks.add(new TemplateBlock(0, 0, 0, null, null, false));
        blocks.add(new TemplateBlock(4, 0, 2, null, null, false));
        Declarations marked = new Declarations(0, VolumeSet.empty(), Collections.singletonList(new Marker("spawn", 1, 1, 2, Marker.facingIndexOf("south"))),
                Collections.<AccessVolume>emptyList(), VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        StructureType house = new StructureType(new ResourceLocation("test:house"), StructureTypeSpec.builder().onlyOnRequest().build(),
                Collections.singletonList(new Template(new ResourceLocation("test:house"), 6, 3, 5, TemplateBlocks.of(blocks), marked)), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
        // A 6 by 5 template with its marker at 1, 2 facing south, worked out by hand for each quarter turn clockwise.
        Object[][] expected = {{Rotation.NONE, 1, 2, "south"}, {Rotation.CLOCKWISE_90, 2, 1, "west"}, {Rotation.CLOCKWISE_180, 4, 2, "north"},
                {Rotation.CLOCKWISE_270, 2, 4, "east"}};
        for (Object[] e : expected) {
            Placement p = planner.evaluateRequest(new FakeTerrain(), LAND, LedgerTestAccess.ledgerForRequests(0), house, 40, 60, (Rotation) e[0], "a").placement;
            assertFalse(p.test());
            assertEquals("a", p.request().key());
            Marker m = p.request().markers().get(0);
            assertEquals((int) e[1] + 40, m.x(), e[0] + " x");
            assertEquals(65, m.y());
            assertEquals((int) e[2] + 60, m.z(), e[0] + " z");
            assertEquals(e[3], m.facingName(), e[0] + " facing");
            // The whole template counts, also its top layer and its outer columns, which hold nothing.
            boolean quarter = e[0] == Rotation.CLOCKWISE_90 || e[0] == Rotation.CLOCKWISE_270;
            assertEquals(quarter ? new BlockPos(44, 66, 65) : new BlockPos(45, 66, 64), p.request().highestCorner(), e[0] + " highest corner");
        }
        assertEquals(4, stats.candidates());
        assertEquals(4, stats.approvals());
    }

    @Test
    void aRequestIsRefusedInLandAPlayerHasSeenAndOverABlockWithSavedData() {
        // The test ruin at 8, 8 stands on columns 8 to 16, so over chunks 0 and 1; its floor is at 64.
        StructureType ruin = type(always());
        for (int cx = -1; cx <= 2; cx++) {
            for (int cz = -1; cz <= 2; cz++) {
                RequestedLand oneSeen = land(Collections.singleton(FakeTerrain.key(cx, cz)), null);
                boolean under = cx >= 0 && cx <= 1 && cz >= 0 && cz <= 1;
                PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
                CandidatePlanner.Outcome o = planner.evaluateRequest(new FakeTerrain(), oneSeen, ledger, ruin, 8, 8, Rotation.NONE, "a");
                assertEquals(under ? RejectionReason.VISITED : null, o.reason, "chunk " + cx + " " + cz);
                assertEquals(under ? 0 : 1, ledger.all().size());
            }
        }
        int[][] chests = {{8, 64, 8, 1}, {16, 64, 16, 1}, {12, 63, 12, 0}, {17, 64, 8, 0}, {12, 65, 12, 0}};
        for (int[] c : chests) {
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            CandidatePlanner.Outcome o = planner.evaluateRequest(new FakeTerrain(), land(Collections.<Long>emptySet(), c), ledger, ruin, 8, 8,
                    Rotation.NONE, "a");
            assertEquals(c[3] == 1 ? RejectionReason.OCCUPIED : null, o.reason, "a chest at " + c[0] + " " + c[1] + " " + c[2]);
            assertEquals(c[3] == 1 ? "a chest" : null, o.detail);
            assertEquals(1 - c[3], ledger.all().size());
        }
    }

    @Test
    void theTwoRulesOfRequestsHaveTheirPlaceInTheOrder() {
        StructureType ruin = type(always());
        RequestedLand both = land(new HashSet<>(java.util.Arrays.asList(FakeTerrain.key(0, 0))), new int[] {8, 64, 8});
        RequestedLand chest = land(Collections.<Long>emptySet(), new int[] {8, 64, 8});
        FakeTerrain old = new FakeTerrain();
        old.oldChunks.add(FakeTerrain.key(0, 0));
        assertEquals(RejectionReason.OLD_TERRAIN, request(old, both, ruin).reason);
        FakeTerrain lake = new FakeTerrain();
        lake.liquid.add(FakeTerrain.key(12, 12));
        assertEquals(RejectionReason.VISITED, request(lake, both, ruin).reason);
        assertEquals(RejectionReason.LIQUID, request(lake, chest, ruin).reason);
        FakeTerrain nearVillage = new FakeTerrain();
        nearVillage.vanilla.add(village(Box.between(20, 64, 8, 28, 70, 16)));
        assertEquals(RejectionReason.VANILLA, request(nearVillage, chest, ruin).reason);
        PlacementLedger taken = ledger();
        assertNotNull(planner.evaluateTest(new FakeTerrain(), taken, ruin, 8, 8, Rotation.NONE).placement);
        assertEquals(RejectionReason.OCCUPIED, planner.evaluateRequest(new FakeTerrain(), chest, taken, ruin, 8, 8, Rotation.NONE, "a").reason);
        assertEquals(RejectionReason.RESERVED, planner.evaluateRequest(new FakeTerrain(), LAND, taken, ruin, 8, 8, Rotation.NONE, "a").reason);
    }

    private CandidatePlanner.Outcome request(Terrain terrain, RequestedLand land, StructureType type) {
        return planner.evaluateRequest(terrain, land, LedgerTestAccess.ledgerForRequests(0), type, 8, 8, Rotation.NONE, "a");
    }

    @Test
    void aRefusedRequestIsCountedAndRecordsNothing() {
        FakeTerrain lake = new FakeTerrain();
        lake.liquid.add(FakeTerrain.key(12, 12));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome o = planner.evaluateRequest(lake, LAND, ledger, type(always()), 8, 8, Rotation.NONE, "a");
        assertEquals(RejectionReason.LIQUID, o.reason);
        assertTrue(ledger.all().isEmpty());
        assertEquals(1, stats.candidates());
        assertEquals(1L, stats.rejections(RejectionReason.LIQUID));

        StructureType unique = type(always().occurrenceLimit(1, StructureTypeSpec.LimitScope.SAVE));
        PlacementLedger real = ledger();
        assertNull(planner.evaluate(new FakeTerrain(), real, 0, 0, unique).reason);
        assertEquals(RejectionReason.LIMIT, planner.evaluateRequest(new FakeTerrain(), LAND, real, unique, 400, 400, Rotation.NONE, "a").reason);
    }

    @Test
    void aRequestIsNotReadyUntilEveryChunkOfTheToldRangeIsThereAndIsThenNotCounted() {
        StructureType ruin = type(always());
        RequiredChunks needed = NeededChunks.of(ruin, 100, -50, Rotation.NONE);
        assertEquals("4 -5 to 6 -3", needed.minChunkX() + " " + needed.minChunkZ() + " to " + needed.maxChunkX() + " " + needed.maxChunkZ());
        assertEquals(7, needed.generateMaxChunkX());
        assertEquals(-2, needed.generateMaxChunkZ());
        for (int cx = needed.minChunkX() - 1; cx <= needed.maxChunkX() + 1; cx++) {
            for (int cz = needed.minChunkZ() - 1; cz <= needed.maxChunkZ() + 1; cz++) {
                FakeTerrain oneMissing = new FakeTerrain();
                oneMissing.notReady.add(FakeTerrain.key(cx, cz));
                boolean inRange = cx >= needed.minChunkX() && cx <= needed.maxChunkX() && cz >= needed.minChunkZ() && cz <= needed.maxChunkZ();
                PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
                CandidatePlanner.Outcome o = planner.evaluateRequest(oneMissing, LAND, ledger, ruin, 100, -50, Rotation.NONE, "a");
                assertEquals(inRange, o.needed != null, "chunk " + cx + " " + cz);
                assertEquals(inRange ? needed.toString() : null, o.needed == null ? null : o.needed.toString(), "the whole range is told");
                assertEquals(inRange ? 0 : 1, ledger.all().size());
            }
        }
        assertEquals(16, stats.candidates(), "only the 16 around the range were judged");
    }

    @Test
    void aRequestIsNotReadyWhileTheGameDecoratesLandThoughEveryChunkIsMarkedDecorated() {
        FakeTerrain terrain = new FakeTerrain();
        terrain.decorating = true;
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome o = planner.evaluateRequest(terrain, LAND, ledger, type(always()), 8, 8, Rotation.NONE, "a");
        assertEquals(NeededChunks.of(type(always()), 8, 8, Rotation.NONE).toString(), o.needed.toString());
        assertTrue(o.notAttempted.contains("later tick"), o.notAttempted);
        assertTrue(ledger.all().isEmpty());
        terrain.decorating = false;
        assertNotNull(planner.evaluateRequest(terrain, LAND, ledger, type(always()), 8, 8, Rotation.NONE, "a").placement);
    }

    @Test
    void theNeededChunksCoverEveryTemplateAndTurnWithTheStructure() {
        List<TemplateBlock> longOnes = new ArrayList<>();
        longOnes.add(new TemplateBlock(0, 0, 0, null, null, false));
        longOnes.add(new TemplateBlock(40, 0, 0, null, null, false));
        Template wide = new Template(new ResourceLocation("test:wide"), 41, 1, 1, TemplateBlocks.of(longOnes), Declarations.none());
        StructureType both = new StructureType(new ResourceLocation("test:both"), always().build(), java.util.Arrays.asList(template(), wide),
                EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
        RequiredChunks asBuilt = NeededChunks.of(both, 0, 0, Rotation.NONE);
        assertEquals(2, asBuilt.maxChunkX(), "x 40 and one more");
        assertEquals(0, asBuilt.maxChunkZ(), "z 8 and one more");
        RequiredChunks turned = NeededChunks.of(both, 0, 0, Rotation.CLOCKWISE_90);
        assertEquals(0, turned.maxChunkX());
        assertEquals(2, turned.maxChunkZ());
        assertEquals(-2, turned.minChunkX());
        StructureType crypt = type(always().underground(10, 40).undergroundShell(3));
        assertEquals(1, NeededChunks.of(crypt, 4, 4, Rotation.NONE).maxChunkX(), "x 12, the shell of 3 and one more");
        assertEquals(0, NeededChunks.of(type(always()), 4, 4, Rotation.NONE).maxChunkX());
        // A type of several dimensions gets the wider answer where the land is not known, and never where it is open to the sky.
        StructureType both2 = type(always().allowDimensions(0, 7));
        boolean wider = false;
        for (int x = 0; x < 16; x++) {
            RequiredChunks before = NeededChunks.of(type(always()), x, 4, Rotation.NONE);
            assertEquals(before.toString(), NeededChunks.of(both2, x, 4, Rotation.NONE, SurfaceMode.INSTANCE).toString());
            RequiredChunks anywhere = NeededChunks.of(both2, x, 4, Rotation.NONE);
            if (before.toString().equals(anywhere.toString())) {
                continue;
            }
            wider = true;
            // In the overworld only what it reads there is waited for.
            FakeTerrain t = new FakeTerrain();
            for (int cx = anywhere.minChunkX(); cx <= anywhere.maxChunkX(); cx++) {
                for (int cz = anywhere.minChunkZ(); cz <= anywhere.maxChunkZ(); cz++) {
                    if (cx < before.minChunkX() || cx > before.maxChunkX() || cz < before.minChunkZ() || cz > before.maxChunkZ()) {
                        t.notReady.add(FakeTerrain.key(cx, cz));
                    }
                }
            }
            assertNull(planner.evaluateTest(t, ledger(), both2, x, 4, Rotation.NONE).notAttempted);
        }
        assertTrue(wider);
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
                Collections.singletonList(new Template(new ResourceLocation("test:long"), 9, 3, 5, TemplateBlocks.of(blocks), d)),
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
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(0, -1)), stats.openApprovals().keySet());
        assertEquals(32, stats.openApprovals().get(0).size());
        assertEquals(32, stats.openApprovals().get(-1).size());
        for (Placement p : overworld.all()) {
            assertTrue(stats.openApprovals().get(0).contains(p.id()));
        }
        for (Placement p : nether.all()) {
            assertTrue(stats.openApprovals().get(-1).contains(p.id()));
        }
        stats.reset();
        assertTrue(stats.openApprovals().isEmpty(), "a new server run starts empty");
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

    private static StructureType typeOf(Template template, StructureTypeSpec.Builder spec) {
        return new StructureType(template.id(), spec.build(), Collections.singletonList(template), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
    }

    /** Ground under the default 9 by 9 floor: x even at {@code even}, x odd at {@code odd}. */
    private static FakeTerrain striped(int even, int odd) {
        FakeTerrain t = new FakeTerrain();
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                t.ground.put(FakeTerrain.key(x, z), x % 2 == 0 ? even : odd);
            }
        }
        return t;
    }

    /** The filled heights of one foundation column, or an empty list. */
    private static List<Integer> filled(CandidatePlanner.Outcome o, int x, int z) {
        List<Integer> ys = new ArrayList<>();
        for (Foundation.Fill f : o.foundation.fills()) {
            if (f.box.minX() == x && f.box.minZ() == z) {
                for (int y = f.box.minY(); y <= f.box.maxY(); y++) {
                    ys.add(y);
                }
            }
        }
        return ys;
    }

    private static boolean inTerrainChange(CandidatePlanner.Outcome o, int x, int y, int z) {
        return o.placement.terrainChangeSpace().contains(x, y, z);
    }

    @Test
    void theFloorSitsOnTheHighestGroundAndAFoundationFillsTheGapsBelow() {
        StructureType slab = type(StructureTypeSpec.builder().chance(0));
        CandidatePlanner.Outcome o = planner.evaluateTest(striped(64, 66), ledger(), slab, 8, 8, Rotation.NONE);
        assertNull(o.reason);
        assertEquals(66, o.placement.anchorY());
        int filledColumns = 0;
        for (int x = 8; x <= 16; x++) {
            for (int z = 8; z <= 16; z++) {
                if (x % 2 == 0) {
                    assertEquals(Collections.singletonList(65), filled(o, x, z), "gap of one block above ground 64 at " + x + "," + z);
                    assertTrue(inTerrainChange(o, x, 65, z), "the foundation is part of the terrain-change space");
                    assertFalse(inTerrainChange(o, x, 64, z), "the ground itself is not filled");
                    filledColumns++;
                } else {
                    assertTrue(filled(o, x, z).isEmpty(), "the floor replaces the ground block at 66");
                    assertFalse(inTerrainChange(o, x, 65, z));
                }
            }
        }
        assertEquals(45, filledColumns);
        assertEquals(9 * 5 + 0, o.foundation.fills().size());
        assertEquals(5, o.foundation.volume().boxes().size(), "the columns of one x line share a box");
        PlacementLedger ledger = ledger();
        assertNull(planner.evaluateTest(striped(64, 66), ledger, slab, 8, 8, Rotation.NONE).reason);
        assertTrue(ledger.all().iterator().next().terrainChangeSpace().contains(8, 65, 8), "the ledger keeps the foundation");
    }

    @Test
    void aFoundationDeeperThanAllowedIsRefusedUnlessHillsideExcavationLowersTheFloor() {
        StructureTypeSpec.Builder steep = StructureTypeSpec.builder().chance(0).maxGroundVariation(10);
        assertEquals(RejectionReason.TERRAIN,
                planner.evaluateTest(striped(64, 70), ledger(), type(steep.foundationDepth(4)), 8, 8, Rotation.NONE).reason,
                "65 to 69 is 5 blocks");
        CandidatePlanner.Outcome deep = planner.evaluateTest(striped(64, 70), ledger(), type(steep.foundationDepth(5)), 8, 8, Rotation.NONE);
        assertNull(deep.reason);
        assertEquals(70, deep.placement.anchorY());
        assertEquals(java.util.Arrays.asList(65, 66, 67, 68, 69), filled(deep, 8, 8));
        CandidatePlanner.Outcome dug = planner.evaluateTest(striped(64, 70), ledger(), type(steep.foundationDepth(4).hillsideExcavation(true)), 8, 8,
                Rotation.NONE);
        assertNull(dug.reason);
        assertEquals(64, dug.placement.anchorY(), "with hillside excavation the floor sits on the lowest ground");
        assertTrue(dug.foundation.fills().isEmpty());
    }

    @Test
    void withoutFoundationsOnlyGroundTheFloorRestsOnIsAccepted() {
        StructureType none = type(StructureTypeSpec.builder().chance(0).foundationDepth(0));
        CandidatePlanner.Outcome rests = planner.evaluateTest(striped(64, 65), ledger(), none, 8, 8, Rotation.NONE);
        assertNull(rests.reason, "the floor at 65 rests on ground at 64");
        assertTrue(rests.foundation.fills().isEmpty());
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(striped(64, 66), ledger(), none, 8, 8, Rotation.NONE).reason);
    }

    @Test
    void aFoundationLeavesPreserveSpacesAndOverhangsAlone() {
        // A 3 by 3 floor at layer 2 over captured air, with a preserve space at layer 1 of the corner column.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(new TemplateBlock(x, 2, z, null, null, false));
                blocks.add(new TemplateBlock(x, 0, z, null, null, true));
            }
        }
        Template preserving = new Template(new ResourceLocation("test:preserving"), 3, 3, 3, TemplateBlocks.of(blocks),
                new Declarations(2, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.<AccessVolume>emptyList(), VolumeSet.empty(), VolumeSet.of(Box.between(0, 1, 0, 0, 1, 0)), VolumeSet.empty()));
        FakeTerrain low = new FakeTerrain();
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 20; z++) {
                low.ground.put(FakeTerrain.key(x, z), 62);
            }
        }
        low.ground.put(FakeTerrain.key(10, 10), 64);
        CandidatePlanner.Outcome o = planner.evaluateTest(low, ledger(), typeOf(preserving, StructureTypeSpec.builder().chance(0)), 8, 8,
                Rotation.NONE);
        assertNull(o.reason);
        assertEquals(62, o.placement.anchorY(), "layer 2 on the highest ground, 64");
        assertTrue(filled(o, 8, 8).isEmpty(), "the preserve space keeps the only gap position of the corner column");
        assertFalse(inTerrainChange(o, 8, 63, 8));
        assertEquals(Collections.singletonList(63), filled(o, 9, 8));
        assertTrue(filled(o, 10, 10).isEmpty());
        assertEquals(7, o.foundation.fills().size());

        // Two floor columns at layer 0 and an overhang at layer 1 above lower ground.
        List<TemplateBlock> ledge = new ArrayList<>();
        ledge.add(new TemplateBlock(0, 0, 0, null, null, false));
        ledge.add(new TemplateBlock(1, 0, 0, null, null, false));
        ledge.add(new TemplateBlock(2, 1, 0, null, null, false));
        Template overhang = new Template(new ResourceLocation("test:overhang"), 3, 2, 1, TemplateBlocks.of(ledge), Declarations.none());
        FakeTerrain dip = new FakeTerrain();
        dip.ground.put(FakeTerrain.key(10, 8), 62);
        CandidatePlanner.Outcome h = planner.evaluateTest(dip, ledger(), typeOf(overhang, StructureTypeSpec.builder().chance(0)), 8, 8,
                Rotation.NONE);
        assertNull(h.reason);
        assertEquals(64, h.placement.anchorY());
        assertTrue(h.foundation.fills().isEmpty(), "the overhang column gets no foundation");
    }

    @Test
    void airUnderASunkFloorIsFilledAndTooMuchOfItIsRefused() {
        // A basement floor at layer 0 under a ground floor at layer 2, sunk 2 blocks into flat ground at 64.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
                blocks.add(new TemplateBlock(x, 2, z, null, null, false));
            }
        }
        Template basement = new Template(new ResourceLocation("test:basement"), 3, 3, 3, TemplateBlocks.of(blocks),
                new Declarations(2, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.<AccessVolume>emptyList(), VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty()));
        StructureType type = typeOf(basement, StructureTypeSpec.builder().chance(0));
        FakeTerrain cave = new FakeTerrain();
        cave.voids.add("8,61,8");
        cave.voids.add("8,60,8");
        CandidatePlanner.Outcome o = planner.evaluateTest(cave, ledger(), type, 8, 8, Rotation.NONE);
        assertNull(o.reason);
        assertEquals(62, o.placement.anchorY());
        assertEquals(java.util.Arrays.asList(60, 61), filled(o, 8, 8), "the cave under the basement floor is filled");
        assertTrue(inTerrainChange(o, 8, 60, 8));
        assertEquals(1, o.foundation.fills().size(), "the other columns stand on solid ground");
        for (int y = 57; y <= 61; y++) {
            cave.voids.add("9," + y + ",9");
        }
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(cave, ledger(), type, 8, 8, Rotation.NONE).reason,
                "5 blocks of air under a floor is deeper than 4");
    }

    @Test
    void aFoundationLeavesClearSpacesUnderAFloorEmpty() {
        // A 3 by 3 floor at layer 1 with a clear space at layer 0 under its corner column.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(new TemplateBlock(x, 1, z, null, null, false));
            }
        }
        Template crawl = new Template(new ResourceLocation("test:crawl"), 3, 2, 3, TemplateBlocks.of(blocks),
                new Declarations(1, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.<AccessVolume>emptyList(), VolumeSet.of(Box.between(0, 0, 0, 0, 0, 0)), VolumeSet.empty(), VolumeSet.empty()));
        FakeTerrain low = new FakeTerrain();
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 20; z++) {
                low.ground.put(FakeTerrain.key(x, z), 62);
            }
        }
        low.ground.put(FakeTerrain.key(10, 10), 64);
        CandidatePlanner.Outcome o = planner.evaluateTest(low, ledger(), typeOf(crawl, StructureTypeSpec.builder().chance(0)), 8, 8,
                Rotation.NONE);
        assertNull(o.reason);
        assertEquals(63, o.placement.anchorY());
        assertTrue(filled(o, 8, 8).isEmpty(), "the clear space under the corner stays as declared");
        assertEquals(Collections.singletonList(63), filled(o, 9, 8));
        assertEquals(7, o.foundation.fills().size());

        // Ground at 63 under the corner lies in the clear space and is removed, so the foundation goes on below it.
        low.ground.put(FakeTerrain.key(8, 8), 63);
        low.voids.add("8,62,8");
        CandidatePlanner.Outcome under = planner.evaluateTest(low, ledger(), typeOf(crawl, StructureTypeSpec.builder().chance(0)), 8, 8,
                Rotation.NONE);
        assertNull(under.reason);
        assertEquals(Collections.singletonList(62), filled(under, 8, 8), "filled below the clear space, down to ground at 61");
    }

    @Test
    void aCandidateWhoseOwnEntranceWouldStayBlockedIsRefusedBeforeAnythingIsWritten() {
        // A 3 by 3 floor with an entrance route outside its blocks, one cell above the ground (y 1),
        // and no clear space over the route.
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 2; x < 5; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        java.util.function.Function<VolumeSet, Template> withClear = clear -> new Template(new ResourceLocation("test:porch"), 5, 3, 3, TemplateBlocks.of(blocks),
                new Declarations(0, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.singletonList(new AccessVolume(Box.between(0, 1, 1, 1, 2, 1), VolumeSet.of(Box.between(0, 0, 1, 1, 0, 1)))),
                        clear, VolumeSet.empty(), VolumeSet.empty()));
        FakeTerrain bump = new FakeTerrain();
        bump.plants.add("8,65,9");
        StructureType open = typeOf(withClear.apply(VolumeSet.empty()), StructureTypeSpec.builder().chance(0).spacing(0));
        assertNull(planner.evaluateTest(new FakeTerrain(), ledger(), open, 8, 8, Rotation.NONE).reason, "an open route on flat ground");
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(bump, ledger(), open, 8, 8, Rotation.NONE).reason,
                "a plant in the route cell 8 65 9");
        StructureType cleared = typeOf(withClear.apply(VolumeSet.of(Box.between(0, 1, 1, 1, 2, 1))), StructureTypeSpec.builder().chance(0).spacing(0));
        assertNull(planner.evaluateTest(bump, ledger(), cleared, 8, 8, Rotation.NONE).reason, "the template's own clear space opens it");

        // A ladder-like template block in route cell (0, 1, 1), turned a quarter: (x, z) becomes
        // (2 - z, x), so it lands at 9 65 8, and route cell (1, 1, 1) at 9 65 9.
        List<TemplateBlock> withLadder = new ArrayList<>(blocks);
        withLadder.add(new TemplateBlock(0, 1, 1, null, null, false));
        StructureType ladder = typeOf(new Template(new ResourceLocation("test:ladder"), 5, 3, 3, TemplateBlocks.of(withLadder),
                new Declarations(0, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.singletonList(new AccessVolume(Box.between(0, 1, 1, 1, 2, 1), VolumeSet.of(Box.between(0, 0, 1, 1, 0, 1)))),
                        VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty())), StructureTypeSpec.builder().chance(0).spacing(0));
        FakeTerrain underLadder = new FakeTerrain();
        underLadder.plants.add("9,65,8");
        assertNull(planner.evaluateTest(underLadder, ledger(), ladder, 8, 8, Rotation.CLOCKWISE_90).reason,
                "the template writes its own block over what grows there");
        FakeTerrain besideLadder = new FakeTerrain();
        besideLadder.plants.add("9,65,9");
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(besideLadder, ledger(), ladder, 8, 8, Rotation.CLOCKWISE_90).reason,
                "the next route cell has no template block");
    }

    @Test
    void aFoundationAndAnotherPlacementsEntranceKeepApartInBothOrders() {
        // The slab's floor sits at 66; its corner column has ground at 63, so its foundation is 64 to 65.
        FakeTerrain pit = new FakeTerrain();
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                pit.ground.put(FakeTerrain.key(x, z), 66);
            }
        }
        pit.ground.put(FakeTerrain.key(8, 8), 63);
        StructureType slab = type(StructureTypeSpec.builder().chance(0).spacing(0).maxGroundVariation(3));
        Candidate entrance = new Candidate(new ResourceLocation("test:other"), new ResourceLocation("test:other"), 0, 30, 60, 30, Rotation.NONE,
                VolumeSet.of(Box.between(30, 60, 30, 32, 62, 32)), VolumeSet.empty(), Collections.singletonList(Box.between(8, 64, 8, 8, 64, 8)),
                VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit.UNLIMITED);

        PlacementLedger entranceFirst = ledger();
        assertTrue(entranceFirst.reserve(entrance).reserved());
        assertEquals(RejectionReason.ACCESS, planner.evaluateTest(pit, entranceFirst, slab, 8, 8, Rotation.NONE).reason,
                "only the foundation meets the entrance route");

        PlacementLedger foundationFirst = ledger();
        CandidatePlanner.Outcome first = planner.evaluateTest(pit, foundationFirst, slab, 8, 8, Rotation.NONE);
        assertNull(first.reason);
        assertEquals(java.util.Arrays.asList(64, 65), filled(first, 8, 8));
        assertEquals(RejectionReason.ACCESS, foundationFirst.reserve(entrance).reason());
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

    @Test
    void theFoundationRebuiltFromARecordIsTheOnePlanned() {
        // The basement template over a cave and a slope, in every rotation, with a clear space under
        // one floor column (kept out of the foundation and so out of the rebuilt one too).
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 4; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
                blocks.add(new TemplateBlock(x, 2, z, null, null, false));
            }
        }
        blocks.add(new TemplateBlock(3, 2, 0, null, null, false));
        Template t = new Template(new ResourceLocation("test:rebuilt"), 4, 3, 4, TemplateBlocks.of(blocks),
                new Declarations(2, VolumeSet.empty(), Collections.<com.mahghuuuls.structureabstractions.definition.Marker>emptyList(),
                        Collections.<AccessVolume>emptyList(), VolumeSet.of(Box.between(3, 1, 0, 3, 1, 0)), VolumeSet.empty(), VolumeSet.empty()));
        for (Rotation r : Rotation.values()) {
            FakeTerrain ground = new FakeTerrain();
            for (int x = 0; x < 30; x++) {
                for (int z = 0; z < 30; z++) {
                    ground.ground.put(FakeTerrain.key(x, z), 63 + (x + z) % 2);
                }
            }
            ground.voids.add("9,61,9");
            ground.voids.add("9,60,9");
            CandidatePlanner.Outcome o = planner.evaluateTest(ground, ledger(), typeOf(t, StructureTypeSpec.builder().chance(0).spacing(0)), 8, 8, r);
            assertNull(o.reason, r.label());
            assertFalse(o.foundation.fills().isEmpty(), r.label());
            Foundation rebuilt = Foundation.fromRecord(o.placement.foundation(), t.view(r), o.placement.anchorX(), o.placement.anchorZ(),
                    t.view(r).whole().offset(o.placement.anchorX(), 0, o.placement.anchorZ()));
            assertEquals(t.identity(), o.placement.templateIdentity(), "the record names the template it was planned with");
            assertEquals(cells(o.foundation), cells(rebuilt), r.label());
        }
    }

    /** Every filled cell with the template block above it, as text, sorted. */
    private static java.util.Set<String> cells(Foundation f) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (Foundation.Fill fill : f.fills()) {
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                out.add(fill.box.minX() + "," + y + "," + fill.box.minZ() + " under " + fill.bottom.x() + "," + fill.bottom.y() + "," + fill.bottom.z());
            }
        }
        return out;
    }

    private static VanillaStructureIndex.Piece village(Box saved) {
        return new VanillaStructureIndex.Piece("Village", "ViSH", saved, VanillaStructureIndex.counted("Village", "ViSH", saved, 255));
    }

    @Test
    void vanillaPiecesAreCheckedAfterTheTerrainAndBeforeTheLedger() {
        // The test ruin at anchor 8, 8 covers x 8 to 16 and z 8 to 16 on flat ground at 64.
        FakeTerrain nearVillage = new FakeTerrain();
        nearVillage.vanilla.add(village(Box.between(20, 64, 8, 28, 70, 16)));
        PlacementLedger ledger = ledger();
        CandidatePlanner.Outcome refused = planner.evaluateTest(nearVillage, ledger, type(always()), 8, 8, Rotation.NONE);
        assertEquals(RejectionReason.VANILLA, refused.reason);
        assertEquals("Village piece ViSH saved " + Box.between(20, 64, 8, 28, 70, 16) + " counted " + Box.between(20, 0, 8, 28, 255, 16),
                refused.detail);
        assertTrue(ledger.all().isEmpty(), "nothing is reserved");

        FakeTerrain fourAway = new FakeTerrain();
        fourAway.vanilla.add(village(Box.between(21, 64, 8, 28, 70, 16)));
        assertNull(planner.evaluateTest(fourAway, ledger(), type(always()), 8, 8, Rotation.NONE).reason);

        // A deep piece under the ruin does not refuse it.
        FakeTerrain overMineshaft = new FakeTerrain();
        Box corridor = Box.between(8, 20, 8, 16, 30, 16);
        overMineshaft.vanilla.add(new VanillaStructureIndex.Piece("Mineshaft", "MSCorridor", corridor, corridor));
        assertNull(planner.evaluateTest(overMineshaft, ledger(), type(always()), 8, 8, Rotation.NONE).reason);

        // The terrain checks come first.
        FakeTerrain steepNearVillage = new FakeTerrain();
        everywhere((x, z) -> steepNearVillage.ground.put(FakeTerrain.key(x, z), x % 2 == 0 ? 64 : 67));
        steepNearVillage.vanilla.add(village(Box.between(20, 64, 8, 28, 70, 16)));
        assertEquals(RejectionReason.TERRAIN, planner.evaluateTest(steepNearVillage, ledger(), type(always()), 8, 8, Rotation.NONE).reason);

        // The ledger's rules come after.
        PlacementLedger taken = ledger();
        taken.reserve(new Candidate(new ResourceLocation("test:other"), new ResourceLocation("test:other"), 0, 8, 0, 8, Rotation.NONE,
                VolumeSet.of(Box.between(8, 0, 8, 23, 255, 23)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit.UNLIMITED));
        assertEquals(RejectionReason.VANILLA, planner.evaluateTest(nearVillage, taken, type(always()), 8, 8, Rotation.NONE).reason);
        assertEquals(RejectionReason.RESERVED, planner.evaluateTest(new FakeTerrain(), taken, type(always()), 8, 8, Rotation.NONE).reason);
    }

    @Test
    void theMiddleOfTheEndIsFreeAndTheCitiesAroundASpotAreAskedForLast() {
        FakeTerrain end = new FakeTerrain();
        end.dimension = 1;
        end.dimensionType = "the_end";
        end.sky = false;
        StructureType house = type(StructureTypeSpec.builder().chance(1).allowDimensionTypes("the_end"));
        CandidatePlanner.Outcome generated = planner.evaluate(end, new PlacementLedger(1, idsFrom(1), () -> { }), 20, 0, house);
        assertEquals(RejectionReason.VANILLA, generated.reason, "world generation keeps 1024 blocks free");
        assertNull(planner.evaluateTest(end, new PlacementLedger(1, idsFrom(1), () -> { }), house, 320, 0, Rotation.NONE).reason, "a test placement may stand there");
        assertEquals(RejectionReason.VANILLA, planner.evaluateTest(end, new PlacementLedger(1, idsFrom(1), () -> { }), house, 150, 0, Rotation.NONE).reason, "but not at the fight");
        assertEquals(1, end.startsAsked.size(), "no land is made around a spot that is refused");
        assertNull(planner.evaluate(end, new PlacementLedger(1, idsFrom(1), () -> { }), 80, 0, house).reason);
        assertEquals(2, end.startsAsked.size());
        end.startsUnknown = "not known";
        assertEquals(RejectionReason.VANILLA, planner.evaluate(end, new PlacementLedger(1, idsFrom(1), () -> { }), 80, 0, house).reason);
        FakeTerrain overworld = new FakeTerrain();
        assertNull(planner.evaluate(overworld, ledger(), 80, 0, type(always())).reason);
        assertTrue(overworld.startsAsked.isEmpty(), "elsewhere the game records far enough");
    }
}
