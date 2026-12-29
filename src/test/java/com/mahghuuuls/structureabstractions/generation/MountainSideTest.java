package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.function.IntBinaryOperator;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.AccessVolume;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** Mountain sides: the open front, the rock behind, the floor, liquids and the foundation. */
class MountainSideTest {

    private static final ResourceLocation GATE = new ResourceLocation("test:gate");
    /** 20 wide and 24 deep: a third is 8 deep and has 160 columns, of which 96 are 60 of 100. */
    private static final int WIDE = 20;
    private static final int DEEP = 24;
    private static final int NEEDED = 96;
    private static final int LOW = 70;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** The cell at a position, or null where a test changes nothing. */
    private interface Cells {
        OpenSpace.Cell at(int x, int y, int z);
    }

    /** Rock up to the height of each column, but for the cells a test changes. */
    private static class Mountain extends SiteModeTest.Land {
        /** Tree wood of one column: its x, its z, and the height up to which it stands right above the ground. */
        int[] wood = {0, 0, -1};

        @Override
        public net.minecraft.block.state.IBlockState block(int x, int y, int z) {
            if (stone.at(x, y, z) != null) {
                return net.minecraft.init.Blocks.COBBLESTONE.getDefaultState();
            }
            return x == wood[0] && z == wood[1] && y <= wood[2] && y > ground.applyAsInt(x, z) ? net.minecraft.init.Blocks.LOG.getDefaultState() : super.block(x, y, z);
        }

        /** Where a boulder stands: rock to every rule, cobblestone by its block. */
        Cells stone = (x, y, z) -> null;
        IntBinaryOperator ground;
        Cells changed = (x, y, z) -> null;

        Mountain(IntBinaryOperator ground) {
            this.ground = ground;
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            OpenSpace.Cell cell = stone.at(x, y, z) != null ? OpenSpace.Cell.ROCK : changed.at(x, y, z);
            return cell != null ? cell : y >= 0 && y <= ground.applyAsInt(x, z) ? OpenSpace.Cell.ROCK : OpenSpace.Cell.OPEN;
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int highestSurface(int x, int z) {
            for (int y = 255; y >= 0; y--) {
                if (cell(x, y, z) != OpenSpace.Cell.OPEN) {
                    return y;
                }
            }
            return -1;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            int y = highestSurface(x, z);
            return y >= 0 && (cell(x, y, z) == OpenSpace.Cell.WATER || cell(x, y, z) == OpenSpace.Cell.LAVA) ? LIQUID : y;
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            for (int at = y; at >= Math.max(0, y - limit); at--) {
                if (cell(x, at, z) == OpenSpace.Cell.ROCK) {
                    return at;
                }
            }
            return NONE;
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return cell(x, y, z) == OpenSpace.Cell.OPEN;
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation(x == 19 && z == 0 ? "minecraft:plains" : "minecraft:extreme_hills");
        }
    }

    /** A floor in layer 0 and a roof in the highest layer over the whole template, front north, cleared between them. */
    private static Template gate(int height) {
        return gate(height, VolumeSet.of(Box.between(0, 1, 0, WIDE - 1, height - 2, DEEP - 1)), Collections.<AccessVolume>emptyList());
    }

    private static Template gate(int height, VolumeSet clear, List<AccessVolume> access) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < WIDE; x++) {
            for (int z = 0; z < DEEP; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
                blocks.add(new TemplateBlock(x, height - 1, z, Blocks.STONEBRICK.getDefaultState(), null, false));
            }
        }
        Declarations declared = new Declarations(0, VolumeSet.empty(), Collections.emptyList(), access, clear, VolumeSet.empty(), VolumeSet.empty()).withFront(2);
        return new Template(GATE, WIDE, height, DEEP, TemplateBlocks.of(blocks), declared);
    }

    private static StructureTypeSpec.Builder spec() {
        return StructureTypeSpec.builder().chance(1).spacing(0).mountainSide();
    }

    private static StructureType type(StructureTypeSpec.Builder spec, int height) {
        return type(spec, gate(height));
    }

    private static StructureType type(StructureTypeSpec.Builder spec, Template template) {
        return new StructureType(GATE, spec.template(GATE).build(), Collections.singletonList(template), EnumSet.allOf(Rotation.class),
                Collections.<String>emptyList());
    }

    private static final CandidatePlanner PLANNER = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    private static CandidatePlanner.Outcome ask(Mountain land, StructureType type, Rotation rotation) {
        return PLANNER.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, rotation);
    }

    private static Placement placed(Mountain land, int height) {
        CandidatePlanner.Outcome o = ask(land, type(spec(), height), Rotation.NONE);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        return o.placement;
    }

    private static void refused(String part, Mountain land, int height) {
        CandidatePlanner.Outcome o = ask(land, type(spec(), height), Rotation.NONE);
        assertEquals(RejectionReason.TERRAIN, o.reason, o.detail);
        assertTrue(o.detail.contains(part), o.detail);
    }

    /** A cliff that rises 10 blocks behind the front of the unturned template. */
    private static int cliff(int x, int z) {
        return z < 10 ? LOW : 95;
    }

    @Test
    void theGateIsTurnedOutOfTheMountainAndNeverStandsOnFlatLand() {
        // The open side is south, west, north, east.
        IntBinaryOperator[] cliffs = {(x, z) -> z >= 14 ? LOW : 95, (x, z) -> x < 10 ? LOW : 95, MountainSideTest::cliff, (x, z) -> x >= 14 ? LOW : 95};
        for (int side = 0; side < 4; side++) {
            CandidatePlanner.Outcome o = ask(new Mountain(cliffs[side]), type(spec(), 11), null);
            assertNotNull(o.placement, side + " " + o.reason + " " + o.detail);
            assertEquals(side, gate(11).view(o.placement.libraryRotation()).front());
            assertEquals(StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE, o.placement.mode());
            assertEquals(LOW, o.placement.anchorY());
        }
        assertEquals(RejectionReason.TERRAIN, ask(new Mountain((x, z) -> LOW), type(spec(), 11), null).reason);
        assertEquals(RejectionReason.TERRAIN, ask(new Mountain((x, z) -> 95), type(spec(), 11), null).reason, "on top of the mountain");
    }

    @Test
    void theFloorLiesOnTheHighestGroundOfThreeFrontColumns() {
        assertEquals(LOW + 2, placed(new Mountain((x, z) -> x == 5 && z == 2 ? LOW + 2 : cliff(x, z)), 11).anchorY());
        assertEquals(LOW, placed(new Mountain((x, z) -> x == 5 && z == 3 ? LOW + 2 : cliff(x, z)), 11).anchorY(), "the fourth column does not count");
        Placement low = placed(new Mountain((x, z) -> x == 5 && z == 0 ? LOW - 6 : cliff(x, z)), 11);
        assertEquals(5, low.foundation().size(), "the foundation fills below the floor");
        refused("5 0 is at y 63, more than 6 below", new Mountain((x, z) -> x == 5 && z == 0 ? LOW - 7 : cliff(x, z)), 11);
    }

    @Test
    void sixtyOfAHundredColumnsBehindAreRockUpToEightAboveTheFloor() {
        java.util.function.IntFunction<Mountain> back = n -> new Mountain((x, z) -> z < 10 ? LOW : z < 16 || (z - 16) * WIDE + x < n ? 95 : LOW);
        assertNotNull(placed(back.apply(NEEDED), 11));
        refused("95 of 160 columns of its back third", back.apply(NEEDED - 1), 11);
        // A cave behind the wall, in more columns than may miss, which the surface does not show.
        java.util.function.IntFunction<Mountain> cave = y -> {
            Mountain land = new Mountain(MountainSideTest::cliff);
            land.changed = (x, at, z) -> at == y && z >= 19 ? OpenSpace.Cell.OPEN : null;
            return land;
        };
        assertNotNull(placed(cave.apply(LOW + 9), 11), "above the wall that counts");
        refused("60 of 160", cave.apply(LOW + 8), 11);
        refused("60 of 160", cave.apply(LOW + 1), 11);
        assertNotNull(placed(cave.apply(LOW + 5), 5), "above a template 5 high");
        refused("60 of 160", cave.apply(LOW + 4), 5);
        Mountain gravel = new Mountain(MountainSideTest::cliff);
        gravel.changed = (x, y, z) -> y == LOW + 3 && z >= 19 ? OpenSpace.Cell.LOOSE : null;
        refused("60 of 160", gravel, 11);
    }

    /** Many mountains at the edge of each rule: whether a chunk is loaded or only an outline of it is known never changes the answer. */
    @Test
    void theAnswerNeverDependsOnWhatIsLoaded() {
        int fits = 0;
        int refused = 0;
        for (int seed = 0; seed < 600; seed++) {
            java.util.Random random = new java.util.Random(seed);
            int[][] real = new int[WIDE][DEEP];
            int[][] shape = new int[WIDE][DEEP];
            int low = LOW - 5 - random.nextInt(3);
            double rock = 0.56 + random.nextDouble() * 0.1;
            for (int x = 0; x < WIDE; x++) {
                for (int z = 0; z < DEEP; z++) {
                    real[x][z] = z < 3 ? random.nextInt(8) == 0 ? low : LOW : z < 16 ? LOW + 4 : random.nextDouble() < rock ? LOW + 8 + random.nextInt(2) : LOW + 6 + random.nextInt(2);
                    shape[x][z] = real[x][z] - (random.nextInt(20) == 0 ? 1 : 0) + (random.nextInt(20) == 0 ? 1 : 0);
                    if (random.nextInt(200) == 0) {
                        // A ravine that the outline does not show, before the gate or in the mountain.
                        shape[x][z] = real[x][z] + 1 + random.nextInt(9);
                    }
                }
            }
            IntBinaryOperator there = (x, z) -> x < 0 || z < 0 || x >= WIDE || z >= DEEP ? LOW : real[x][z];
            IntBinaryOperator foretold = (x, z) -> x < 0 || z < 0 || x >= WIDE || z >= DEEP ? LOW : shape[x][z];
            CandidatePlanner.Outcome loaded = ask(new Mountain(there), type(spec(), 11), Rotation.NONE);
            CandidatePlanner.Outcome ahead = ask(new Mountain(there) {
                @Override
                public int highestSurface(int x, int z) {
                    return foretold.applyAsInt(x, z);
                }

                @Override
                public int groundHeight(int x, int z, boolean allowWater) {
                    assertTrue(asked.contains((x >> 4) + " " + (z >> 4)), "read before it was made readable");
                    return there.applyAsInt(x, z);
                }
            }, type(spec(), 11), Rotation.NONE);
            assertEquals(loaded.reason, ahead.reason, "seed " + seed + ": " + loaded.detail + " / " + ahead.detail);
            assertEquals(loaded.placement == null, ahead.placement == null);
            assertTrue(loaded.placement == null || loaded.placement.anchorY() == ahead.placement.anchorY());
            fits += loaded.placement != null ? 1 : 0;
            refused += loaded.placement == null ? 1 : 0;
        }
        assertTrue(fits > 40 && refused > 40, fits + " " + refused);
    }

    @Test
    void noLiquidLiesInItsSpaceOrBeforeIt() {
        Mountain land = new Mountain(MountainSideTest::cliff);
        for (OpenSpace.Cell liquid : new OpenSpace.Cell[] {OpenSpace.Cell.WATER, OpenSpace.Cell.LAVA}) {
            land.changed = (x, y, z) -> x == 7 && y == LOW + 10 && z == 12 ? liquid : null;
            refused("a liquid lies in its space at 7 80 12", land, 11);
            land.changed = (x, y, z) -> x == 7 && y == LOW + 11 && z == 12 ? liquid : null;
            assertNotNull(placed(land, 11), "above its space");
            land.changed = (x, y, z) -> x == 7 && y == LOW && z == 1 ? liquid : null;
            refused("7 1 is topped by a liquid", land, 11);
        }
    }

    @Test
    void theFoundationIsSixDeepForEverySizeUnlessTheAuthorSetsIt() {
        Mountain ravine = new Mountain(MountainSideTest::cliff);
        ravine.changed = (x, y, z) -> x == 4 && z == 12 && y >= LOW - 6 && y < LOW ? OpenSpace.Cell.OPEN : null;
        assertEquals(6, placed(ravine, 11).foundation().size());
        ravine.changed = (x, y, z) -> x == 4 && z == 12 && y >= LOW - 7 && y < LOW ? OpenSpace.Cell.OPEN : null;
        refused("within the foundation depth of 6", ravine, 11);
        assertNotNull(ask(ravine, type(spec().foundationDepth(7), 11), Rotation.NONE).placement);
        assertEquals(6, type(spec(), 11).foundationDepth(), "24 wide, for which another kind has 6 too");
        List<TemplateBlock> corner = Collections.singletonList(new TemplateBlock(99, 0, 0, Blocks.STONE.getDefaultState(), null, false));
        Declarations wide = new Declarations(0, VolumeSet.of(Box.between(0, 0, 0, 99, 4, 9)), Collections.emptyList(), Collections.emptyList(), VolumeSet.empty(),
                VolumeSet.empty(), VolumeSet.empty()).withFront(2);
        Template big = new Template(GATE, 100, 5, 10, TemplateBlocks.of(corner), wide);
        for (StructureTypeSpec.Builder b : new StructureTypeSpec.Builder[] {spec(), StructureTypeSpec.builder()}) {
            StructureType type = new StructureType(GATE, b.template(GATE).build(), Collections.singletonList(big), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
            assertEquals(type.spec().placementMode() == StructureTypeSpec.PlacementMode.SURFACE ? 10 : 6, type.foundationDepth());
        }
    }

    @Test
    void floatingLandMustBeThick() {
        Mountain floating = new Mountain(MountainSideTest::cliff);
        // The floor block replaces the top ground block, so four more lie below it.
        floating.changed = (x, y, z) -> y < LOW - 4 ? OpenSpace.Cell.OPEN : null;
        assertNotNull(placed(floating, 11));
        floating.changed = (x, y, z) -> y < LOW - 3 ? OpenSpace.Cell.OPEN : null;
        refused("less than 4 blocks thick", floating, 11);
    }

    @Test
    void theBiomeOfEveryColumnCounts() {
        ResourceLocation hills = new ResourceLocation("minecraft:extreme_hills");
        Mountain land = new Mountain(MountainSideTest::cliff);
        assertEquals(RejectionReason.BIOME, ask(land, type(spec().allowBiomes(hills), 11), Rotation.NONE).reason, "one front column lies in the plains");
        assertNotNull(ask(land, type(spec().allowBiomes(hills).biomeCheck(StructureTypeSpec.BiomeCheck.ANCHOR), 11), Rotation.NONE).placement);
    }

    @Test
    void aPartAsksItsFrontItsSpaceAndItsFloorAndNeverTheRock() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(spec(), 11);
        Mountain land = new Mountain(MountainSideTest::cliff);
        Placement p = PLANNER.evaluateTest(land, ledger, type, 0, 0, Rotation.NONE).placement;
        assertNotNull(p);
        land.ground = (x, z) -> LOW;
        assertNull(check(land, ledger, p, type), "the mountain is not counted again");
        land.ground = (x, z) -> x == 5 && z == 2 ? LOW + 1 : cliff(x, z);
        assertEquals("ground changed", check(land, ledger, p, type));
        for (int bottom : new int[] {LOW - 7, 20}) {
            land.ground = (x, z) -> x == 5 && z == 2 ? bottom : cliff(x, z);
            assertNull(check(land, ledger, p, type), "a hole before the gate, down to " + bottom);
            land.ground = (x, z) -> bottom;
            assertEquals(bottom == 20 ? "ground changed" : null, check(land, ledger, p, type), "ground everywhere at " + bottom);
        }
        for (int lost : new int[] {64, 65}) {
            // Three rows before the gate and rows of its floor, all in one part.
            land.ground = (x, z) -> x >= 8 && z >= 0 && z * 12 + x - 8 < lost ? 20 : cliff(x, z);
            assertEquals(lost > 64 ? "ground changed" : null, check(land, ledger, p, type), lost + " columns before the gate and under it");
            land.ground = (x, z) -> x >= 8 && z >= 0 && z * 12 + x - 8 < lost ? z < 3 ? LOW - 7 : 20 : cliff(x, z);
            assertEquals(lost > 64 ? "ground changed" : null, check(land, ledger, p, type), lost + " columns, those before the gate within the foundation");
        }
        for (int top : new int[] {LOW, -1}) {
            // One of 65 low columns has a trunk in its ground, or none has.
            land.ground = (x, z) -> x >= 8 && z >= 0 && z * 12 + x - 8 < 65 ? x == 19 && z == 2 ? LOW - 8 : 20 : cliff(x, z);
            land.wood = new int[] {19, 2, top};
            assertEquals(top < 0 ? "ground changed" : null, check(land, ledger, p, type), "wood up to " + top + " beside 64 lost columns");
        }
        land.wood = new int[] {0, 0, -1};
        for (int deep = 7; deep <= 10; deep++) {
            int bottom = LOW - deep;
            land.ground = (x, z) -> x == 5 && z == 2 ? bottom : cliff(x, z);
            for (int top = bottom; top <= LOW; top++) {
                land.wood = new int[] {5, 2, top};
                assertNull(check(land, ledger, p, type), "ground at " + deep + " below the floor, wood up to " + top);
            }
        }
        land.wood = new int[] {0, 0, -1};
        land.ground = MountainSideTest::cliff;
        Cells boulder = (x, y, z) -> x >= 4 && x <= 6 && z >= 1 && z <= 3 && y >= LOW - 1 && y <= LOW + 4 && y != LOW + 2 ? OpenSpace.Cell.ROCK : null;
        land.stone = boulder;
        assertNull(check(land, ledger, p, type), "a boulder before the gate, one of its layers open");
        land.ground = (x, z) -> x == 5 && z == 2 ? LOW + 1 : cliff(x, z);
        land.stone = (x, y, z) -> y > LOW + 1 ? boulder.at(x, y, z) : null;
        assertEquals("ground changed", check(land, ledger, p, type), "soil under the boulder lies above the floor");
        land.ground = (x, z) -> x == 5 && z == 2 ? LOW - 7 : cliff(x, z);
        land.stone = (x, y, z) -> y > LOW ? boulder.at(x, y, z) : null;
        assertNull(check(land, ledger, p, type), "a boulder over a hole");
        // Floor and ground are apart here, with a liquid between them that the boulder covers.
        land.stone = (x, y, z) -> y > LOW ? boulder.at(x, y, z) : null;
        land.ground = (x, z) -> x == 5 && z == 2 ? LOW - 3 : cliff(x, z);
        assertNull(check(land, ledger, p, type), "a boulder over ground 3 below the floor");
        for (OpenSpace.Cell liquid : new OpenSpace.Cell[] {OpenSpace.Cell.WATER, OpenSpace.Cell.LAVA}) {
            for (int at = LOW - 2; at <= LOW; at++) {
                int y0 = at;
                land.changed = (x, y, z) -> x == 5 && z == 2 && y == y0 ? liquid : null;
                assertEquals("ground changed", check(land, ledger, p, type), liquid + " at " + at + " under a boulder");
            }
        }
        land.changed = (x, y, z) -> null;
        land.wood = new int[] {5, 2, LOW - 6};
        land.ground = (x, z) -> x == 5 && z == 2 ? LOW - 9 : cliff(x, z);
        assertNull(check(land, ledger, p, type), "a boulder over a trunk in the ground");
        land.wood = new int[] {0, 0, -1};
        land.stone = (x, y, z) -> null;
        land.ground = MountainSideTest::cliff;
        land.changed = (x, y, z) -> x == 7 && y == LOW + 5 && z == 12 ? OpenSpace.Cell.WATER : null;
        assertEquals("ground changed", check(land, ledger, p, type));
        land.changed = (x, y, z) -> x == 4 && z == 12 && y >= LOW - 7 && y < LOW ? OpenSpace.Cell.OPEN : null;
        assertNull(check(land, ledger, p, type), "a hole under its floor");
    }

    @Test
    void aBoulderInAnEntranceRouteThatIsNotClearedStopsTheGateBeforeItIsBuilt() {
        VolumeSet inside = VolumeSet.of(Box.between(0, 1, 3, WIDE - 1, 9, DEEP - 1));
        VolumeSet route = VolumeSet.of(Box.between(4, 1, 0, 6, 3, 2));
        List<AccessVolume> access = Collections.singletonList(new AccessVolume(route.boxes().get(0), VolumeSet.empty()));
        for (boolean cleared : new boolean[] {false, true}) {
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            StructureType type = type(spec(), gate(11, cleared ? inside.union(route) : inside, access));
            Mountain land = new Mountain(MountainSideTest::cliff);
            Placement p = PLANNER.evaluateTest(land, ledger, type, 0, 0, Rotation.NONE).placement;
            assertNotNull(p);
            assertNull(check(land, ledger, p, type));
            land.stone = (x, y, z) -> x == 5 && z == 1 && y >= LOW + 1 && y <= LOW + 2 ? OpenSpace.Cell.ROCK : null;
            assertEquals(cleared ? null : "ground changed", check(land, ledger, p, type), "in the route, cleared " + cleared);
            land.stone = (x, y, z) -> x == 5 && z == 1 && y >= LOW + 4 && y <= LOW + 5 ? OpenSpace.Cell.ROCK : null;
            assertNull(check(land, ledger, p, type), "above the route");
            land.stone = (x, y, z) -> x == 12 && z == 1 && y >= LOW + 1 && y <= LOW + 2 ? OpenSpace.Cell.ROCK : null;
            assertNull(check(land, ledger, p, type), "beside the route");
        }
    }

    private static String check(Mountain now, PlacementLedger ledger, Placement p, StructureType type) {
        for (Part part : p.parts()) {
            PartBuilder.Check check = PartBuilder.check(now, ledger, p, part, type, type.templates().get(0), part.area());
            if (check.reason != null) {
                return check.reason;
            }
        }
        return null;
    }
}
