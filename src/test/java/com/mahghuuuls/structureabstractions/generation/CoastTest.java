package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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

/** Coasts: the turn to the sea, the shares of sea and land, the biomes and the foundation. */
class CoastTest {

    private static final ResourceLocation HARBOR = new ResourceLocation("test:harbor");
    private static final int SURFACE = 62;
    /** 30 wide and 45 deep: a third is 15 deep and has 450 columns, of which 315 are 70 of 100. */
    private static final int WIDE = 30;
    private static final int DEEP = 45;
    private static final int NEEDED = 315;
    private static final int GROUND = 2;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Land and sea by the height of the ground; the columns with a sea floor lie in an ocean, the others on a beach. */
    static class Coast extends SiteModeTest.Land {
        /** Tree wood of one column: its x, its z, and the height up to which it stands right above the ground. */
        int[] wood = {0, 0, -1};

        @Override
        public net.minecraft.block.state.IBlockState block(int x, int y, int z) {
            if (stone(x, y, z)) {
                return net.minecraft.init.Blocks.COBBLESTONE.getDefaultState();
            }
            return x == wood[0] && z == wood[1] && y <= wood[2] && y > floor.applyAsInt(x, z) ? net.minecraft.init.Blocks.LOG.getDefaultState() : super.block(x, y, z);
        }

        /** A boulder in one column: its x, its z, its lowest and its highest block. */
        int[] boulder = {0, 0, 1, 0};

        private boolean stone(int x, int y, int z) {
            return x == boulder[0] && z == boulder[1] && y >= boulder[2] && y <= boulder[3];
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return stone(x, y, z) || y <= floor.applyAsInt(x, z) ? ChunkSummary.Kind.SOLID : y <= SURFACE ? ChunkSummary.Kind.WATER : ChunkSummary.Kind.OPEN;
        }

        IntBinaryOperator floor;
        IntBinaryOperator lava = (x, z) -> 0;
        /** 0 for a sea biome, 1 for a beach, 2 for a swamp. */
        IntBinaryOperator biome = (x, z) -> floor.applyAsInt(x, z) < SURFACE ? 0 : 1;

        Coast(IntBinaryOperator floor) {
            this.floor = floor;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            int ground = Math.max(floor.applyAsInt(x, z), x == boulder[0] && z == boulder[1] ? boulder[3] : 0);
            return lava.applyAsInt(x, z) == 1 || (ground < SURFACE && !allowWater) ? LIQUID : ground;
        }

        @Override
        public int highestSurface(int x, int z) {
            return Math.max(SURFACE, floor.applyAsInt(x, z));
        }

        @Override
        public int waterDepth(int x, int z) {
            return Math.max(0, SURFACE - floor.applyAsInt(x, z));
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            for (int at = y; at >= y - limit; at--) {
                if (stone(x, at, z) || at <= floor.applyAsInt(x, z)) {
                    return at;
                }
            }
            return NONE;
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return y > highestSurface(x, z);
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation(new String[] {"minecraft:ocean", "minecraft:beaches", "minecraft:swampland"}[biome.applyAsInt(x, z)]);
        }

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.singleton(new String[] {"OCEAN", "BEACH", "SWAMP"}[biome.applyAsInt(x, z)]);
        }
    }

    /** A floor in layer 2 over the whole template, front north, which is z 0 to 14, with one pile down to layer 0 at the front. */
    private static Template harbor() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < WIDE; x++) {
            for (int z = 0; z < DEEP; z++) {
                blocks.add(new TemplateBlock(x, GROUND, z, Blocks.PLANKS.getDefaultState(), null, false));
            }
        }
        blocks.add(new TemplateBlock(4, 0, 4, Blocks.LOG.getDefaultState(), null, false));
        Declarations declared = new Declarations(GROUND, VolumeSet.empty(), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.of(Box.between(0, GROUND + 1, 0, WIDE - 1, 7, DEEP - 1)), VolumeSet.empty(), VolumeSet.empty()).withFront(2);
        return new Template(HARBOR, WIDE, 9, DEEP, TemplateBlocks.of(blocks), declared);
    }

    private static StructureTypeSpec.Builder spec() {
        return StructureTypeSpec.builder().chance(1).spacing(0).coast();
    }

    private static StructureType type(StructureTypeSpec.Builder spec, Set<Rotation> rotations) {
        return new StructureType(HARBOR, spec.template(HARBOR).build(), Collections.singletonList(harbor()), rotations, Collections.<String>emptyList());
    }

    private static final CandidatePlanner PLANNER = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    private static CandidatePlanner.Outcome ask(Coast coast, StructureTypeSpec.Builder spec, Rotation rotation) {
        return PLANNER.evaluateTest(coast, LedgerTestAccess.ledgerForRequests(0), type(spec, EnumSet.allOf(Rotation.class)), 0, 0, rotation);
    }

    /** Sea in front of the unturned template, land from z 15 on. */
    private static int plain(int x, int z) {
        return z < 15 ? 50 : 63;
    }

    private static void refused(String part, Coast coast, StructureTypeSpec.Builder spec) {
        CandidatePlanner.Outcome o = ask(coast, spec, Rotation.NONE);
        assertEquals(RejectionReason.TERRAIN, o.reason, o.detail);
        assertTrue(o.detail.contains(part), o.detail);
    }

    private static Placement placed(Coast coast, StructureTypeSpec.Builder spec) {
        CandidatePlanner.Outcome o = ask(coast, spec, Rotation.NONE);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        return o.placement;
    }

    @Test
    void theStructureIsTurnedUntilItsFrontFacesTheSea() {
        // South, west, north, east: the sea begins 15 columns inside every turned template there.
        IntBinaryOperator[] seas = {(x, z) -> z >= 30 ? 50 : 63, (x, z) -> x < 15 ? 50 : 63, CoastTest::plain, (x, z) -> x >= 30 ? 50 : 63};
        for (int side = 0; side < 4; side++) {
            CandidatePlanner.Outcome o = ask(new Coast(seas[side]), spec(), null);
            assertNotNull(o.placement, side + " " + o.reason + " " + o.detail);
            Placement p = o.placement;
            assertEquals(side, harbor().view(p.libraryRotation()).front(), "the front of the turn that was taken");
            assertEquals(StructureTypeSpec.PlacementMode.COAST, p.mode());
            assertEquals(SURFACE - GROUND, p.anchorY(), "the ground layer level with the top water block");
            boolean alongX = side == 1 || side == 3;
            Box space = p.structureSpace().bounds();
            assertEquals(alongX ? DEEP : WIDE, space.sizeX(), "the records hold the turn that was taken, not every turn");
            assertEquals(alongX ? WIDE : DEEP, space.sizeZ());
            assertTrue(p.parts().size() > 1);
        }
        assertEquals(RejectionReason.TERRAIN, ask(new Coast((x, z) -> 63), spec(), null).reason, "no sea on any side");
    }

    @Test
    void aRotationThatWasAskedForIsKept() {
        Coast coast = new Coast(CoastTest::plain);
        assertNotNull(ask(coast, spec(), Rotation.NONE).placement);
        for (Rotation other : EnumSet.complementOf(EnumSet.of(Rotation.NONE))) {
            assertEquals(RejectionReason.TERRAIN, ask(coast, spec(), other).reason, other.label());
        }
    }

    @Test
    void seventyOfAHundredColumnsInFrontAreDeepEnoughSea() {
        // n columns of the front third are 2 deep, the others 1.
        java.util.function.IntFunction<Coast> front = n -> new Coast((x, z) -> z >= 15 ? 63 : z >= 0 && z * WIDE + x < n ? 60 : 61);
        assertNotNull(placed(front.apply(NEEDED), spec()));
        refused("314 of 450 columns of its front third", front.apply(NEEDED - 1), spec());
        assertNotNull(placed(front.apply(0), spec().waterDepth(1, 1)), "the author allows water 1 deep; the highest depth does not count");
        refused("0 of 450", front.apply(450), spec().waterDepth(3, 60));
    }

    @Test
    void seventyOfAHundredColumnsBehindAreLand() {
        java.util.function.IntFunction<Coast> back = n -> new Coast((x, z) -> z < 15 ? 50 : z < 30 || (z - 30) * WIDE + x < n ? 63 : 58);
        assertNotNull(placed(back.apply(NEEDED), spec()));
        refused("314 of 450 columns of its back third", back.apply(NEEDED - 1), spec());
        // Water that is not the sea, such as a lake one block higher, is no land either.
        refused("columns of its back third are land", new Lake(), spec());
    }

    /** The coast with a lake at y 63 behind it, which the cheap look does not tell from land. */
    private static final class Lake extends Coast {
        Lake() {
            super(CoastTest::plain);
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            return z >= 30 && !allowWater ? LIQUID : super.groundHeight(x, z, allowWater);
        }
    }

    /** The coast when none of it is generated yet: only an outline of its surface is known, a block off here and there and without its ravines. */
    private static final class Outlined extends Coast {
        final IntBinaryOperator outline;

        Outlined(IntBinaryOperator floor, IntBinaryOperator outline) {
            super(floor);
            this.outline = outline;
        }

        @Override
        public int highestSurface(int x, int z) {
            return Math.max(SURFACE, outline.applyAsInt(x, z));
        }

        @Override
        public int waterDepth(int x, int z) {
            return Math.max(0, SURFACE - outline.applyAsInt(x, z));
        }

        @Override
        public int waterDepthInFull(int x, int z) {
            return super.waterDepth(x, z);
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            assertTrue(asked.contains((x >> 4) + " " + (z >> 4)), "read before it was made readable");
            return super.groundHeight(x, z, allowWater);
        }
    }

    /** Many coasts at the edge of each rule: whether a chunk is loaded or only foretold never changes the answer. */
    @Test
    void theAnswerNeverDependsOnWhatIsLoaded() {
        int fits = 0;
        int refused = 0;
        for (int seed = 0; seed < 600; seed++) {
            java.util.Random random = new java.util.Random(seed);
            int depth = 1 + random.nextInt(3);
            int[][] real = new int[WIDE][DEEP];
            int[][] shape = new int[WIDE][DEEP];
            // Shares near 70 of 100, and hills near the highest ground that is allowed.
            double deep = 0.66 + random.nextDouble() * 0.1;
            double land = 0.66 + random.nextDouble() * 0.1;
            int most = SURFACE + type(spec(), EnumSet.of(Rotation.NONE)).maxGroundVariation();
            int hills = random.nextInt(3);
            for (int x = 0; x < WIDE; x++) {
                for (int z = 0; z < DEEP; z++) {
                    real[x][z] = z < 15 ? SURFACE - (random.nextDouble() < deep ? depth : depth - 1) : z < 30 || random.nextDouble() < land ? SURFACE + 1 : SURFACE - 1;
                    if (z >= 15 && random.nextInt(400) < hills) {
                        real[x][z] = most + random.nextInt(2);
                    }
                    shape[x][z] = real[x][z] - (random.nextInt(20) == 0 ? 1 : 0) + (random.nextInt(20) == 0 ? 1 : 0);
                    if (real[x][z] > SURFACE && random.nextInt(300) == 0) {
                        // A ravine takes the top of a hill away that the outline still shows.
                        shape[x][z] = most + 3;
                    }
                }
            }
            IntBinaryOperator there = (x, z) -> x < 0 || z < 0 || x >= WIDE || z >= DEEP ? 50 : real[x][z];
            IntBinaryOperator foretold = (x, z) -> x < 0 || z < 0 || x >= WIDE || z >= DEEP ? 50 : shape[x][z];
            StructureTypeSpec.Builder spec = spec().waterDepth(depth, 60);
            CandidatePlanner.Outcome loaded = ask(new Coast(there), spec, Rotation.NONE);
            Outlined land2 = new Outlined(there, foretold);
            land2.biome = (x, z) -> there.applyAsInt(x, z) < SURFACE ? 0 : 1;
            CandidatePlanner.Outcome ahead = ask(land2, spec().waterDepth(depth, 60), Rotation.NONE);
            assertEquals(loaded.reason, ahead.reason, "seed " + seed + ": " + loaded.detail + " / " + ahead.detail);
            assertEquals(loaded.placement == null, ahead.placement == null);
            fits += loaded.placement != null ? 1 : 0;
            refused += loaded.placement == null ? 1 : 0;
        }
        assertTrue(fits > 40 && refused > 40, fits + " " + refused);
    }

    @Test
    void landAsLowAsTheSeaIsNotRefusedByTheOutlineAlone() {
        // The ground behind lies as high as the sea; the outline shows it one block lower, as water one block deep.
        IntBinaryOperator low = (x, z) -> z < 15 ? 50 : SURFACE;
        Outlined land = new Outlined(low, (x, z) -> z < 15 ? 50 : SURFACE - 1);
        land.biome = (x, z) -> z < 15 ? 0 : 1;
        assertNotNull(placed(new Coast(low), spec()));
        assertNotNull(placed(land, spec()));
    }

    @Test
    void iceOnTheSeaIsNoLandBehind() {
        // All behind is a frozen sea: its ice is ground to stand on, but the sea is below it.
        Coast frozen = new Coast((x, z) -> 50) {
            @Override
            public int groundHeight(int x, int z, boolean allowWater) {
                return z >= 15 ? SURFACE : super.groundHeight(x, z, allowWater);
            }
        };
        refused("0 of 450 columns of its back third", frozen, spec());
        // Water one block deep is not refused by the surface alone, so the ice itself must tell.
        Coast shallow = new Coast((x, z) -> z < 15 ? 50 : SURFACE - 1) {
            @Override
            public int groundHeight(int x, int z, boolean allowWater) {
                return z >= 15 ? SURFACE : super.groundHeight(x, z, allowWater);
            }
        };
        refused("0 of 450 columns of its back third are land", shallow, spec());
    }

    @Test
    void oneColumnInFrontLiesInASeaBiome() {
        Coast river = new Coast(CoastTest::plain);
        river.biome = (x, z) -> 2;
        refused("of the kind OCEAN", river, spec());
        river.biome = (x, z) -> x == 0 && z == 14 ? 0 : 2;
        assertNotNull(placed(river, spec()), "the last column of the front third");
        river.biome = (x, z) -> x == 0 && z == 15 ? 0 : 2;
        refused("of the kind OCEAN", river, spec());
    }

    @Test
    void noGroundIsHigherThanTheVariationAndNoLavaIsThere() {
        java.util.function.IntFunction<Coast> hill = top -> new Coast((x, z) -> x == 20 && z == 40 ? top : plain(x, z));
        assertNotNull(placed(hill.apply(SURFACE + 5), spec().maxGroundVariation(5)));
        refused("20 40 is at y 68", hill.apply(SURFACE + 6), spec().maxGroundVariation(5));
        Coast hot = new Coast(CoastTest::plain);
        hot.lava = (x, z) -> x == 20 && z == 20 ? 1 : 0;
        refused("20 20 is topped by lava", hot, spec());
    }

    @Test
    void theFrontThirdStandsOnItsPilesAndTheRestOnAFoundation() {
        // A strip 4 deep in the middle third, and one column with a hole.
        Coast coast = new Coast((x, z) -> z < 15 ? 30 : z < 18 ? 58 : 63);
        Placement p = placed(coast, spec().foundationDepth(5));
        assertEquals(3 * WIDE * (SURFACE - 1 - 58), p.foundation().size());
        assertEquals(15, p.foundation().bounds().minZ(), "nothing in the front third, whose sea is 32 deep");
        coast.floor = (x, z) -> z < 15 ? 30 : x == 7 && z == 40 ? 55 : 63;
        refused("no ground within the foundation depth of 5", coast, spec().foundationDepth(5));
        assertEquals(6, placed(coast, spec().foundationDepth(6)).foundation().size(), "a ravine in one column is filled");
    }

    @Test
    void theBiomesAreAskedWhereTheStructureStandsOnLand() {
        ResourceLocation beach = new ResourceLocation("minecraft:beaches");
        assertNotNull(placed(new Coast(CoastTest::plain), spec().allowBiomes(beach)), "the front lies in the ocean");
        Coast swamp = new Coast(CoastTest::plain);
        swamp.biome = (x, z) -> z < 15 ? 0 : x == 3 && z == 30 ? 2 : 1;
        assertEquals(RejectionReason.BIOME, ask(swamp, spec().allowBiomes(beach), Rotation.NONE).reason, "every column of the back third counts");
        swamp.biome = (x, z) -> z < 15 ? 0 : x == 3 && z == 29 ? 2 : 1;
        assertNotNull(placed(swamp, spec().allowBiomes(beach)), "the middle third does not count");
        swamp.biome = (x, z) -> z < 15 ? 0 : x == 14 && z == 37 ? 1 : 2;
        assertNotNull(placed(swamp, spec().allowBiomes(beach).biomeCheck(StructureTypeSpec.BiomeCheck.ANCHOR)), "the middle column of the back third");
        // A turn that is refused by its land tells more than one refused by its biome.
        assertEquals(RejectionReason.TERRAIN, ask(new Coast((x, z) -> 63), spec().allowBiomes(beach), null).reason);
    }

    @Test
    void aBoulderInARouteOfTheBackIsARiseAtEveryHeight() {
        for (boolean cleared : new boolean[] {false, true}) {
            Box route = Box.between(20, GROUND + 2, 40, 20, GROUND + 3, 40);
            Declarations declared = new Declarations(GROUND, VolumeSet.empty(), Collections.emptyList(), Collections.singletonList(new AccessVolume(route, VolumeSet.empty())),
                    cleared ? VolumeSet.of(route) : VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty()).withFront(2);
            Template template = new Template(HARBOR, WIDE, 9, DEEP, harbor().blocks(), declared);
            StructureType type = new StructureType(HARBOR, spec().maxGroundVariation(5).template(HARBOR).build(), Collections.singletonList(template),
                    EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            Coast coast = new Coast(CoastTest::plain);
            CandidatePlanner.Outcome made = PLANNER.evaluateTest(coast, ledger, type, 0, 0, Rotation.NONE);
            assertNotNull(made.placement, made.reason + " " + made.detail);
            Placement p = made.placement;
            int floor = p.anchorY() + GROUND;
            coast.boulder = new int[] {p.anchorX() + 20, p.anchorZ() + 40, floor + 2, floor + 6};
            String reason = null;
            for (Part part : p.parts()) {
                String now = PartBuilder.check(coast, ledger, p, part, type, template, part.area()).reason;
                reason = reason == null ? now : reason;
            }
            assertEquals(cleared ? null : "ground changed", reason, "cleared " + cleared);
        }
    }

    @Test
    void aPartAsksEachColumnAndNeverTheShares() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(spec().maxGroundVariation(5).foundationDepth(5), EnumSet.allOf(Rotation.class));
        Coast coast = new Coast(CoastTest::plain);
        Placement p = PLANNER.evaluateTest(coast, ledger, type, 0, 0, Rotation.NONE).placement;
        assertNotNull(p);
        StructureType later = type(spec().maxGroundVariation(0).foundationDepth(0), EnumSet.allOf(Rotation.class));
        coast.floor = (x, z) -> z < 15 ? 63 : 59;
        assertNull(check(coast, ledger, p, later), "the shares are not counted again, and the settings are those of the approval");
        coast.floor = (x, z) -> x == 20 && z == 40 ? 68 : plain(x, z);
        assertEquals("ground changed", check(coast, ledger, p, later));
        coast.floor = (x, z) -> x == 20 && z == 40 ? 55 : plain(x, z);
        assertNull(check(coast, ledger, p, later), "a hole deeper than the foundation");
        coast.floor = (x, z) -> z >= 15 ? 55 : plain(x, z);
        assertEquals("ground changed", check(coast, ledger, p, later), "no ground under the back");
        int lowest = 56;
        for (int ground = lowest - 1; ground >= lowest - 4; ground--) {
            int bottom = ground;
            coast.floor = (x, z) -> x == 20 && z == 40 ? bottom : plain(x, z);
            for (int top = bottom; top <= 60; top++) {
                coast.wood = new int[] {20, 40, top};
                assertNull(check(coast, ledger, p, later), "ground " + ground + ", wood up to " + top);
            }
        }
        coast.wood = new int[] {0, 0, -1};
        coast.floor = CoastTest::plain;
        for (int z : new int[] {5, 40}) {
            coast.boulder = new int[] {20, z, 68, 71};
            assertNull(check(coast, ledger, p, later), "a boulder at " + z);
        }
        coast.floor = (x, z) -> x == 20 && z == 40 ? 67 : plain(x, z);
        assertNull(check(coast, ledger, p, later), "ground at the highest planned one under the boulder");
        coast.floor = (x, z) -> x == 20 && z == 40 ? 68 : plain(x, z);
        coast.boulder = new int[] {20, 40, 69, 71};
        assertEquals("ground changed", check(coast, ledger, p, later), "a rise under a boulder");
        coast.floor = (x, z) -> x == 20 && z == 40 ? 40 : plain(x, z);
        assertNull(check(coast, ledger, p, later), "a hole under a boulder");
        coast.boulder = new int[] {20, 40, 60, 71};
        assertNull(check(coast, ledger, p, later), "a boulder that hides the hole under it");
        for (int lost : new int[] {63, 64}) {
            coast.boulder = new int[] {20, 30, 60, 71};
            coast.floor = (x, z) -> x == 20 && z == 30 || x >= 8 && x < 24 && z >= 24 && z < 30 && (z - 24) * 16 + x - 8 < lost ? 20 : plain(x, z);
            assertEquals(lost > 63 ? "ground changed" : null, check(coast, ledger, p, later), "a boulder that hides a hole, and " + lost + " more columns");
        }
        // The land under a boulder counts as deep as the foundation reaches, and no deeper.
        int reach = p.anchorY() + later.templates().get(0).declarations().groundLevel() - 1 - p.planFoundationDepth();
        for (int under : new int[] {reach, reach - 1}) {
            coast.floor = (x, z) -> x == 20 && z == 30 ? under : x >= 8 && x < 24 && z >= 24 && z < 28 ? 20 : plain(x, z);
            assertEquals(under < reach ? "ground changed" : null, check(coast, ledger, p, later), "a boulder over ground at " + under + " and 64 lost columns");
        }
        coast.boulder = new int[] {20, 40, 60, 71};
        coast.floor = (x, z) -> x == 20 && z == 40 ? 59 : plain(x, z);
        assertNull(check(coast, ledger, p, later), "a boulder that rests on the ground");
        for (int ground = 50; ground <= 59; ground++) {
            int land = ground;
            coast.floor = (x, z) -> x == 20 && z == 40 ? land : plain(x, z);
            assertNull(check(coast, ledger, p, later), "a boulder over ground at " + ground);
        }
        coast.floor = (x, z) -> x == 20 && z == 5 ? 20 : plain(x, z);
        coast.boulder = new int[] {20, 5, 60, 71};
        assertNull(check(coast, ledger, p, later), "a boulder over the sea in front");
        coast.floor = (x, z) -> x == 20 && z == 10 || x >= 8 && x < 24 && z >= 18 && z < 22 ? 20 : plain(x, z);
        coast.boulder = new int[] {20, 10, 60, 71};
        assertNull(check(coast, ledger, p, later), "a boulder over the sea in front, and 64 lost columns behind it");
        coast.boulder = new int[] {0, 0, 1, 0};
        coast.floor = (x, z) -> z < 15 ? 20 : 63;
        assertNull(check(coast, ledger, p, later), "the front third needs no floor");
    }

    private static String check(Coast now, PlacementLedger ledger, Placement p, StructureType type) {
        for (Part part : p.parts()) {
            PartBuilder.Check check = PartBuilder.check(now, ledger, p, part, type, harbor(), part.area());
            if (check.reason != null) {
                return check.reason;
            }
        }
        return null;
    }

    @Test
    void aCoastFillsDeeperThanOtherTypesUnlessItsAuthorSaysOtherwise() {
        assertEquals(20, type(spec(), EnumSet.allOf(Rotation.class)).foundationDepth());
        assertEquals(3, type(spec().foundationDepth(3), EnumSet.allOf(Rotation.class)).foundationDepth());
    }
}
