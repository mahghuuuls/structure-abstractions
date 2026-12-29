package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.BlockDirt;
import net.minecraft.block.BlockDoublePlant;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** The soft slope: its shape, its blocks, what it leaves out, and that it belongs to the placement. */
class SoftSlopeTest {

    private static final ResourceLocation INN = new ResourceLocation("test:inn");
    private static final int WIDE = 12;
    private static final int DEEP = 10;
    private static final int FLOOR = 70;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Land by the height of its ground, with single blocks changed by a test. */
    private static class Place extends SiteModeTest.Land {
        IntBinaryOperator ground;
        IBlockState top = Blocks.GRASS.getDefaultState();
        IBlockState under = Blocks.DIRT.getDefaultState();
        final Map<String, IBlockState> changed = new HashMap<>();
        /** Chunks that are not generated: their blocks are not known. */
        boolean ahead;
        String old = "";

        Place(IntBinaryOperator ground) {
            this.ground = ground;
        }

        Place set(int x, int y, int z, IBlockState state) {
            changed.put(x + " " + y + " " + z, state);
            return this;
        }

        private IBlockState real(int x, int y, int z) {
            IBlockState state = changed.get(x + " " + y + " " + z);
            int g = ground.applyAsInt(x, z);
            return state != null ? state : y > g ? Blocks.AIR.getDefaultState() : y == g ? top : y > g - 4 ? under : Blocks.STONE.getDefaultState();
        }

        @Override
        public IBlockState block(int x, int y, int z) {
            return ahead ? null : real(x, y, z);
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            return BlockKinds.cell(real(x, y, z));
        }

        @Override
        public int highestSurface(int x, int z) {
            int y = 255;
            while (real(x, y, z).getMaterial() == Material.AIR) {
                y--;
            }
            return y;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            for (int y = 255; y >= 0; y--) {
                IBlockState state = real(x, y, z);
                if (state.getMaterial().isLiquid()) {
                    return LIQUID;
                }
                if (cell(x, y, z) != OpenSpace.Cell.OPEN) {
                    return y;
                }
            }
            return NONE;
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            for (int at = y; at >= Math.max(0, y - limit); at--) {
                OpenSpace.Cell cell = cell(x, at, z);
                if (cell != OpenSpace.Cell.OPEN && cell != OpenSpace.Cell.WATER && cell != OpenSpace.Cell.LAVA) {
                    return at;
                }
            }
            return NONE;
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return real(x, y, z).getMaterial() == Material.AIR;
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            return !old.equals(chunkX + " " + chunkZ);
        }
    }

    /** A floor over the whole template in layer 0, cleared above. */
    private static Template inn(Declarations declared) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < WIDE; x++) {
            for (int z = 0; z < DEEP; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.PLANKS.getDefaultState(), null, false));
            }
        }
        return new Template(INN, WIDE, 5, DEEP, TemplateBlocks.of(blocks), declared);
    }

    private static Declarations declared(List<Box> routes, VolumeSet preserve) {
        List<AccessVolume> access = new ArrayList<>();
        for (Box route : routes) {
            access.add(new AccessVolume(route, VolumeSet.empty()));
        }
        return new Declarations(0, VolumeSet.empty(), Collections.emptyList(), access, VolumeSet.of(Box.between(0, 1, 0, WIDE - 1, 4, DEEP - 1)), preserve, VolumeSet.empty());
    }

    private static Template inn() {
        return inn(declared(Collections.<Box>emptyList(), VolumeSet.empty()));
    }

    private static StructureTypeSpec.Builder spec() {
        return StructureTypeSpec.builder().chance(1).spacing(0).maxGroundVariation(5).foundationDepth(9).softSlope();
    }

    private static StructureType type(StructureTypeSpec.Builder spec, Template template) {
        return new StructureType(INN, spec.template(INN).build(), Collections.singletonList(template), EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
    }

    private static final CandidatePlanner PLANNER = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    private static Placement placed(Place place, StructureTypeSpec.Builder spec, Template template) {
        CandidatePlanner.Outcome o = PLANNER.evaluateTest(place, LedgerTestAccess.ledgerForRequests(0), type(spec, template), 0, 0, Rotation.NONE);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        assertEquals(FLOOR, o.placement.anchorY() + template.declarations().groundLevel(), "the floor lies on the highest ground");
        return o.placement;
    }

    /** What is added beside the template, by position. */
    private static Map<String, IBlockState> added(SiteWork work) {
        Map<String, IBlockState> cells = new TreeMap<>();
        work.in(Box.between(-100, 0, -100, 200, 0, 200), (column, state) -> {
            for (int y = column.minY(); y <= column.maxY(); y++) {
                assertNull(cells.put(column.minX() + " " + y + " " + column.minZ(), state), "one cell twice");
            }
        });
        return cells;
    }

    private static void assertInside(SiteWork work, Placement p, String why) {
        for (String cell : added(work).keySet()) {
            String[] at = cell.split(" ");
            assertTrue(p.terrainChangeSpace().contains(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2])), why + ", at " + cell);
        }
    }

    private static int away(int x, int z) {
        int dx = Math.max(Math.max(-x, x - (WIDE - 1)), 0);
        int dz = Math.max(Math.max(-z, z - (DEEP - 1)), 0);
        return Math.max(dx, dz);
    }

    /** The highest ground lies under the inn alone. */
    private static IntBinaryOperator hill(int step) {
        return (x, z) -> away(x, z) == 0 ? FLOOR : FLOOR - step;
    }

    @Test
    void theGroundFallsByOneWithEveryColumnAndNothingIsDug() {
        Place place = new Place(hill(3));
        Map<String, IBlockState> cells = added(placed(place, spec(), inn()).work());
        int count = 0;
        for (int x = -10; x < WIDE + 10; x++) {
            for (int z = -10; z < DEEP + 10; z++) {
                for (int y = FLOOR - 9; y <= FLOOR + 3; y++) {
                    int d = away(x, z);
                    boolean raised = d > 0 && y > FLOOR - 3 && y <= FLOOR - d;
                    IBlockState expected = !raised ? null : y == FLOOR - d ? place.top : place.under;
                    assertEquals(expected, cells.get(x + " " + y + " " + z), x + " " + y + " " + z);
                    count += raised ? 1 : 0;
                }
            }
        }
        assertEquals(count, cells.size());
        assertTrue(count > 0);
    }

    @Test
    void itIsAsWideAsTheVariationLessOneAndAtMostSeven() {
        for (int[] pair : new int[][] {{0, 0}, {1, 0}, {2, 1}, {5, 4}, {8, 7}, {20, 7}}) {
            StructureType type = type(spec().maxGroundVariation(pair[0]).foundationDepth(24), inn());
            assertEquals(pair[1], type.slopeWidth(), "variation " + pair[0]);
            assertEquals(pair[1] > 0, type.builtInParts());
            Placement p = placed(new Place(hill(20)), spec().maxGroundVariation(pair[0]).foundationDepth(24), inn());
            Box bounds = p.work().isEmpty() ? p.structureSpace().bounds() : p.work().bounds();
            assertEquals(-pair[1], bounds.minX());
            assertEquals(DEEP - 1 + pair[1], bounds.maxZ());
            assertEquals(pair[1], p.slope());
        }
        assertEquals(0, type(StructureTypeSpec.builder().chance(1).maxGroundVariation(5), inn()).slopeWidth(), "off unless it is asked for");
        assertEquals(0, type(spec().caveFloor(6, 60), inn()).slopeWidth(), "only on the ground surface");
    }

    @Test
    void itIsMadeOfTheLandItLiesOn() {
        IBlockState snow = Blocks.SNOW_LAYER.getDefaultState();
        IBlockState red = Blocks.SAND.getStateFromMeta(1);
        for (IBlockState[] land : new IBlockState[][] {{Blocks.SAND.getDefaultState(), Blocks.SANDSTONE.getDefaultState()}, {red, Blocks.HARDENED_CLAY.getDefaultState()},
                {Blocks.MYCELIUM.getDefaultState(), Blocks.DIRT.getDefaultState()}, {Blocks.NETHERRACK.getDefaultState(), Blocks.NETHERRACK.getDefaultState()},
                {Blocks.END_STONE.getDefaultState(), Blocks.END_STONE.getDefaultState()}}) {
            Place place = new Place(hill(3));
            place.top = land[0];
            place.under = land[1];
            Map<String, IBlockState> cells = added(placed(place, spec(), inn()).work());
            assertEquals(land[0], cells.get("-1 " + (FLOOR - 1) + " 4"));
            assertEquals(land[1], cells.get("-1 " + (FLOOR - 2) + " 4"));
        }
        Place place = new Place(hill(3));
        for (int x = -9; x < 0; x++) {
            place.set(x, FLOOR - 2, 4, snow);
        }
        Map<String, IBlockState> cells = added(placed(place, spec(), inn()).work());
        assertEquals(snow, cells.get("-1 " + FLOOR + " 4"), "the snow lies on top again");
        assertEquals(snow, cells.get("-2 " + (FLOOR - 1) + " 4"));
        assertEquals(place.top, cells.get("-2 " + (FLOOR - 2) + " 4"));
        assertNull(cells.get("-1 " + FLOOR + " 5"));
    }

    @Test
    void whatIsNoLandStaysAsItIs() {
        IBlockState ore = Blocks.COAL_ORE.getDefaultState();
        IBlockState[] kept = {Blocks.WATER.getDefaultState(), Blocks.LAVA.getDefaultState(), Blocks.ICE.getDefaultState(), Blocks.PACKED_ICE.getDefaultState(),
                Blocks.LOG.getDefaultState(), Blocks.LEAVES.getDefaultState(), Blocks.BROWN_MUSHROOM_BLOCK.getDefaultState(), Blocks.PLANKS.getDefaultState(),
                Blocks.COBBLESTONE.getDefaultState(), Blocks.CACTUS.getDefaultState(), Blocks.CHORUS_PLANT.getDefaultState(), Blocks.TORCH.getDefaultState(), ore};
        for (IBlockState state : kept) {
            Place place = new Place(hill(3)).set(-1, state == ore ? FLOOR - 3 : FLOOR - 2, 4, state);
            Map<String, IBlockState> cells = added(placed(place, spec(), inn()).work());
            for (int y = FLOOR - 9; y <= FLOOR + 2; y++) {
                assertNull(cells.get("-1 " + y + " 4"), state + " at " + y);
            }
            assertNotNull(cells.get("-1 " + (FLOOR - 1) + " 6"), "the slope lies around " + state);
        }
        Place high = new Place(hill(3)).set(-1, FLOOR + 6, 4, Blocks.LEAVES.getDefaultState());
        assertNotNull(added(placed(high, spec(), inn()).work()).get("-1 " + (FLOOR - 1) + " 4"), "leaves far above are not in the way");
        Place cactus = new Place(hill(3)).set(-2, FLOOR - 2, 4, Blocks.CACTUS.getDefaultState());
        Map<String, IBlockState> cells = added(placed(cactus, spec(), inn()).work());
        for (String beside : new String[] {"-1 " + (FLOOR - 2) + " 4", "-2 " + (FLOOR - 2) + " 3", "-2 " + (FLOOR - 2) + " 5"}) {
            assertNull(cells.get(beside), "a block beside a cactus breaks it");
        }
    }

    @Test
    void smallPlantsGiveWayAndNoHalfOfOneIsLeft() {
        IBlockState lower = Blocks.DOUBLE_PLANT.getDefaultState();
        IBlockState upper = lower.withProperty(BlockDoublePlant.HALF, BlockDoublePlant.EnumBlockHalf.UPPER);
        Place place = new Place(hill(3)).set(-1, FLOOR - 2, 4, Blocks.TALLGRASS.getDefaultState()).set(-2, FLOOR - 2, 6, lower).set(-2, FLOOR - 1, 6, upper);
        Map<String, IBlockState> cells = added(placed(place, spec(), inn()).work());
        assertEquals(place.top, cells.get("-1 " + (FLOOR - 1) + " 4"));
        assertEquals(place.top, cells.get("-2 " + (FLOOR - 2) + " 6"));
        assertEquals(Blocks.AIR.getDefaultState(), cells.get("-2 " + (FLOOR - 1) + " 6"), "the upper half goes with the lower one");
        Place reed = new Place(hill(3));
        for (int y = FLOOR - 2; y <= FLOOR + 1; y++) {
            reed.set(-1, y, 4, Blocks.REEDS.getDefaultState());
        }
        assertNull(added(placed(reed, spec(), inn()).work()).get("-1 " + (FLOOR - 1) + " 4"), "a plant higher than the floor stays");
    }

    @Test
    void whatTheStructureKeepsOpenStaysOpen() {
        Box route = Box.between(-3, 1, 4, 0, 2, 4);
        Map<String, IBlockState> cells = added(placed(new Place(hill(3)), spec(), inn(declared(Collections.singletonList(route), VolumeSet.empty()))).work());
        assertNull(cells.get("-1 " + (FLOOR - 1) + " 4"), "the entrance route");
        assertNotNull(cells.get("-1 " + (FLOOR - 1) + " 5"));
        VolumeSet keep = VolumeSet.of(Box.between(-2, -4, 6, -1, -1, 6));
        cells = added(placed(new Place(hill(3)), spec(), inn(declared(Collections.<Box>emptyList(), keep))).work());
        assertNull(cells.get("-1 " + (FLOOR - 1) + " 6"), "the preserve space");
        assertNotNull(cells.get("-1 " + (FLOOR - 1) + " 5"));
    }

    @Test
    void besideARavineItEnds() {
        // The foundation depth is 9: a column whose ground lies 9 below the floor is raised, one block deeper is not.
        for (int deep : new int[] {9, 10}) {
            Place place = new Place((x, z) -> away(x, z) == 0 ? FLOOR : x < 0 ? FLOOR - deep : FLOOR - 1);
            Placement p = placed(place, spec(), inn());
            assertEquals(deep == 9, added(p.work()).containsKey("-1 " + (FLOOR - 1) + " 4"), "ground " + deep + " below the floor");
            assertInside(p.work(), p, "ground " + deep + " below the floor");
        }
    }

    @Test
    void theLandBesideNeverRefusesASpotButItMustBeNew() {
        Place wild = new Place((x, z) -> away(x, z) == 0 ? FLOOR : x < 0 ? 20 : FLOOR + 30);
        for (int z = -5; z < 20; z++) {
            wild.set(WIDE + 1, FLOOR + 31, z, Blocks.LAVA.getDefaultState());
        }
        assertTrue(placed(wild, spec(), inn()).work().isEmpty());
        Place old = new Place(hill(3));
        old.old = "-1 -1";
        CandidatePlanner.Outcome o = PLANNER.evaluateTest(old, LedgerTestAccess.ledgerForRequests(0), type(spec(), inn()), 0, 0, Rotation.NONE);
        assertEquals(RejectionReason.OLD_TERRAIN, o.reason, o.detail);
        StructureTypeSpec.Builder plain = StructureTypeSpec.builder().chance(1).spacing(0).maxGroundVariation(5).foundationDepth(9);
        assertNotNull(PLANNER.evaluateTest(old, LedgerTestAccess.ledgerForRequests(0), type(plain, inn()), 0, 0, Rotation.NONE).placement, "without a slope nothing beside is asked");
    }

    @Test
    void landThatIsNotThereYetGivesTheSpaceOfTheWidestSlope() {
        Place place = new Place(hill(1));
        place.ahead = true;
        Placement p = placed(place, spec(), inn());
        assertTrue(p.work().isEmpty(), "its blocks are not known");
        assertEquals(4, p.slope());
        for (int x = -6; x < WIDE + 6; x++) {
            for (int z = -6; z < DEEP + 6; z++) {
                for (int y = FLOOR - 12; y <= FLOOR + 1; y++) {
                    boolean ring = away(x, z) >= 1 && away(x, z) <= 4 && y <= FLOOR && y > FLOOR - 9;
                    boolean inside = away(x, z) == 0 && p.terrainChangeSpace().contains(x, y, z);
                    assertEquals(ring || inside, p.terrainChangeSpace().contains(x, y, z), x + " " + y + " " + z);
                }
            }
        }
        // The real land turns out lower than the preview: all of it stays inside what was reserved.
        for (int real = 1; real <= 12; real++) {
            Place later = new Place(hill(real));
            SiteWork work = SoftSlope.work(later, p, inn(), SoftSlope.columns(p, inn().view(Rotation.NONE)));
            assertInside(work, p, "ground " + real + " below the floor");
            assertEquals(real < 2 || real > 9, work.isEmpty(), "ground " + real + " below the floor");
        }
    }

    @Test
    void thePartsTogetherMakeTheWholeSlope() {
        // From 8 8 on, so the slope begins in areas that the inn does not reach.
        IntBinaryOperator hill = (x, z) -> hill(3).applyAsInt(x - 8, z - 8);
        Place place = new Place(hill);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(spec(), inn());
        Placement p = PLANNER.evaluateTest(place, ledger, type, 8, 8, Rotation.NONE).placement;
        Map<String, IBlockState> whole = added(p.work());
        Map<String, IBlockState> parts = new TreeMap<>();
        int beside = 0;
        for (Part part : p.parts()) {
            PartBuilder.Check check = PartBuilder.check(place, ledger, p, part, type, inn(), part.area());
            assertNull(check.reason, check.detail);
            Map<String, IBlockState> here = added(check.work);
            assertTrue(Collections.disjoint(here.keySet(), parts.keySet()));
            parts.putAll(here);
            beside += p.structureSpace().bounds().withinColumns(part.area()) == null ? 1 : 0;
        }
        assertEquals(whole, parts);
        assertTrue(beside > 0, "a part that holds only the slope");
        for (IBlockState wild : Arrays.asList(Blocks.WATER.getDefaultState(), Blocks.LOG.getDefaultState())) {
            Place later = new Place(hill);
            for (int x = 0; x < 8; x++) {
                later.set(x, FLOOR - 2, 6, wild);
            }
            for (Part part : p.parts()) {
                assertNull(PartBuilder.check(later, ledger, p, part, type, inn(), part.area()).reason, "a pond or a tree beside it stops no part");
            }
        }
        Place old = new Place(hill(3));
        Placement corner = placed(old, spec(), inn());
        old.old = "-1 -1";
        assertTrue(corner.parts().stream().anyMatch(part -> PartBuilder.check(old, ledger, corner, part, type, inn(), part.area()).reason != null), "old land under the slope");
    }

    /** What the slope only took away is no block of the build: grass that grows there later is no damage. */
    @Test
    void aPlaceThatWasOnlyEmptiedMayGrowOver() {
        Place place = new Place(hill(1));
        BlockPos tall = new BlockPos(-1, FLOOR, 3);
        for (int step = 2; step <= 3; step++) {
            place.ground = hill(step);
            place.changed.clear();
            for (int y = FLOOR - step + 1; y <= FLOOR; y++) {
                place.set(-1, y, 3, Blocks.TALLGRASS.getDefaultState());
            }
            Template template = inn();
            Placement p = placed(place, spec(), template);
            assertEquals(Blocks.AIR.getDefaultState(), added(p.work()).get("-1 " + FLOOR + " 3"), "the grass above the slope goes");
            BuiltBlocks built = BuiltBlocks.of(template, p);
            Map<BlockPos, IBlockState> world = new HashMap<>();
            Box columns = built.columns();
            for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
                for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                    built.in(cx, cz).forEach((x, y, z, state) -> {
                        assertTrue(state.getMaterial() != Material.AIR, "air is no placed block");
                        world.put(new BlockPos(x, y, z), state);
                    });
                }
            }
            assertNull(changed(template, p, world));
            world.put(tall, Blocks.TALLGRASS.getDefaultState());
            assertNull(changed(template, p, world), "grass that grew above the slope");
            world.put(new BlockPos(-1, FLOOR - 1, 3), Blocks.PLANKS.getDefaultState());
            assertTrue(changed(template, p, world).contains("-1 " + (FLOOR - 1) + " 3"));
        }
    }

    private static String changed(Template template, Placement p, Map<BlockPos, IBlockState> world) {
        return BuiltBlocks.changed(template, p, template.blocks().size(), at -> true, new BuiltBlocks.Blocks() {
            @Override
            public net.minecraft.block.Block at(BlockPos pos) {
                return world.getOrDefault(pos, Blocks.AIR.getDefaultState()).getBlock();
            }

            @Override
            public boolean air(BlockPos pos) {
                return at(pos) == Blocks.AIR;
            }
        });
    }

    /** Below a roof the ground is found from the floor, not from the sky: the slope is the same as in the open. */
    @Test
    void theSlopeBelowARoofIsTheOneInTheOpen() {
        Placement p = placed(new Place(hill(3)), spec(), inn());
        Place cave = new Place(hill(3)) {
            @Override
            public boolean roofed() {
                return true;
            }

            @Override
            public int groundHeight(int x, int z, boolean allowWater) {
                return 100;
            }
        };
        for (int x = -10; x < WIDE + 10; x++) {
            for (int z = -10; z < DEEP + 10; z++) {
                cave.set(x, 100, z, Blocks.STONE.getDefaultState());
            }
        }
        SiteWork work = SoftSlope.work(cave, p, inn(), Box.between(-20, 0, -20, WIDE + 20, 0, DEEP + 20));
        assertFalse(added(work).isEmpty());
        assertEquals(added(p.work()), added(work));
    }

    @Test
    void twoStructuresBesideEachOtherNeverCoverEachOther() {
        for (boolean far : new boolean[] {false, true}) {
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            Place place = new Place((x, z) -> FLOOR);
            StructureType type = type(spec(), inn());
            assertNotNull(PLANNER.evaluateTest(place, ledger, type, 0, 0, Rotation.NONE).placement);
            // Each has a slope of 4 columns.
            CandidatePlanner.Outcome beside = PLANNER.evaluateTest(place, ledger, type, WIDE + (far ? 8 : 7), 0, Rotation.NONE);
            assertEquals(far, beside.placement != null, beside.reason + " " + beside.detail);
            CandidatePlanner.Outcome before = PLANNER.evaluateTest(place, ledger, type, -WIDE - (far ? 8 : 7), 0, Rotation.NONE);
            assertEquals(far, before.placement != null, before.reason + " " + before.detail);
        }
    }

    @Test
    void aFloorWithAGapIsFollowedAndAnOverhangCanStandOverTheSlope() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < WIDE; x++) {
            for (int z = 0; z < DEEP; z++) {
                // An L: no floor where both are high; a roof over all of it.
                if (x < 5 || z < 5) {
                    blocks.add(new TemplateBlock(x, 0, z, Blocks.PLANKS.getDefaultState(), null, false));
                }
                blocks.add(new TemplateBlock(x, 4, z, Blocks.PLANKS.getDefaultState(), null, false));
            }
        }
        Template template = new Template(INN, WIDE, 5, DEEP, TemplateBlocks.of(blocks), declared(Collections.<Box>emptyList(), VolumeSet.empty()));
        Place place = new Place((x, z) -> x >= 0 && z >= 0 && (x < 5 && z < DEEP || z < 5 && x < WIDE) ? FLOOR : FLOOR - 3);
        Map<String, IBlockState> cells = added(placed(place, spec(), template).work());
        assertEquals(place.top, cells.get("5 " + (FLOOR - 1) + " 7"), "inside the corner of the L");
        assertEquals(place.top, cells.get("6 " + (FLOOR - 2) + " 7"));
        assertFalse(cells.containsKey("8 " + (FLOOR - 1) + " 8"));
        assertEquals(BlockDirt.DirtType.DIRT, cells.get("5 " + (FLOOR - 2) + " 7").getValue(BlockDirt.VARIANT));
    }
}
