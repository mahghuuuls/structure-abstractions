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
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.util.ResourceLocation;

class CandidatePlannerTest {

    private static final ResourceLocation PLAINS = new ResourceLocation("minecraft:plains");
    private static final ResourceLocation DESERT = new ResourceLocation("minecraft:desert");

    private final GenerationStats stats = new GenerationStats();
    private final CandidatePlanner planner = new CandidatePlanner(stats, null);
    private long nextId = 1;

    /** Flat ground at 64 everywhere unless a column is overridden. */
    private static final class FakeTerrain implements Terrain {
        int dimension;
        boolean sky = true;
        long seed = 1234;
        int height = 256;
        final Map<Long, Integer> ground = new HashMap<>();
        final Set<Long> liquid = new HashSet<>();
        final Map<Long, ResourceLocation> biomes = new HashMap<>();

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
                VolumeSet.of(Box.between(8, 0, 8, 23, 255, 23)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), false));
        assertEquals(RejectionReason.RESERVED, planner.evaluate(new FakeTerrain(), taken, 0, 0, type(always())).reason);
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
