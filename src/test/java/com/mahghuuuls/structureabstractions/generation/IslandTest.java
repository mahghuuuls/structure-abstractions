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
import java.util.List;
import java.util.Map;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.BlockPlanks;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** Islands: the depth of the sea, the site, the fill and the check of a part. */
class IslandTest {

    private static final ResourceLocation ISLE = new ResourceLocation("test:isle");
    private static final int SURFACE = 62;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** The depth of one column of real blocks, top block first at y 70, with stone from the end of them down. */
    private static int depth(IBlockState... fromTop) {
        java.util.function.IntFunction<IBlockState> column = y -> y > 70 ? Blocks.AIR.getDefaultState()
                : 70 - y < fromTop.length ? fromTop[70 - y] : Blocks.STONE.getDefaultState();
        GroundRule.Kinds kinds = y -> BlockKinds.of(column.apply(y));
        return GroundRule.waterDepth(kinds, BlockKinds.waterOrIce(column.apply(SURFACE)), SURFACE, ChunkOutline.highest(kinds, 255));
    }

    private static IBlockState[] column(IBlockState... at63AndBelow) {
        IBlockState[] all = new IBlockState[7 + at63AndBelow.length];
        java.util.Arrays.fill(all, Blocks.AIR.getDefaultState());
        System.arraycopy(at63AndBelow, 0, all, 7, at63AndBelow.length);
        return all;
    }

    @Test
    void theDepthOfTheSeaIsCountedFromItsSurfaceToTheFirstGround() {
        IBlockState air = Blocks.AIR.getDefaultState();
        IBlockState water = Blocks.WATER.getDefaultState();
        IBlockState ice = Blocks.ICE.getDefaultState();
        assertEquals(3, depth(column(air, water, water, water)));
        assertEquals(1, depth(column(air, water)));
        assertEquals(3, depth(column(air, ice, water, water)), "ice on the sea is water");
        assertEquals(3, depth(column(Blocks.SNOW_LAYER.getDefaultState(), ice, water, water)), "snow on the ice changes nothing");
        assertEquals(3, depth(column(Blocks.WATERLILY.getDefaultState(), water, water, water)));
        assertEquals(1, depth(column(air, water, ice, water)), "ice deeper down is ground");
        assertEquals(2, depth(column(air, water, water, Blocks.GRAVEL.getDefaultState(), air)), "gravel is ground");
        assertEquals(4, depth(column(air, water, water, Blocks.REEDS.getDefaultState(), water)), "what grows in the water is passed over");
        assertEquals(0, depth(column(air, water, water, Blocks.LAVA.getDefaultState())), "lava below");
        assertEquals(0, depth(column(air, Blocks.LAVA.getDefaultState())), "lava is no water");
        assertEquals(0, depth(column(air, Blocks.PACKED_ICE.getDefaultState(), water)), "packed ice is land");
        assertEquals(0, depth(column(air, Blocks.STONE.getDefaultState())), "land");
        assertEquals(0, depth(column(air, air, water)), "water below the sea's surface");
        assertEquals(0, depth(column(water, water)), "water above the sea's surface");
        IBlockState[] ship = column(air, water, water);
        ship[2] = Blocks.STONEBRICK.getDefaultState();
        assertEquals(0, depth(ship), "something stands over the water");
        assertEquals(0, GroundRule.waterDepth(y -> ChunkSummary.Kind.WATER, true, SURFACE, SURFACE), "no floor");
    }

    @Test
    void aChunksOutlineHoldsTheDepthOfEachColumn() {
        // Off the diagonal, so swapped x and z read another column.
        ChunkSummary s = ChunkSummaryTest.chunk(0, 0, 40, (x, y, z) -> y > SURFACE || y <= (x == 3 && z == 1 ? 30 : 40) ? null
                : x == 1 && z == 5 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.WATER);
        ChunkOutline o = s.outline();
        assertEquals(22, o.waterDepth(0, 0));
        assertEquals(22, o.waterDepth(1, 3));
        assertEquals(0, o.waterDepth(1, 5));
        assertEquals(32, o.waterDepth(3, 1));
        assertEquals(1, o.waterDepthsUnlike(ChunkSummaryTest.chunk(0, 0, 40, (x, y, z) -> y > SURFACE || y <= 40 ? null
                : x == 1 && z == 5 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.WATER).outline()));
    }

    /** Open sea with a floor that a test shapes: ground height by column; at or above the surface it is land. */
    static class Sea extends SiteModeTest.Land {
        java.util.function.IntBinaryOperator floor = (x, z) -> 40;

        @Override
        public int waterDepth(int x, int z) {
            return Math.max(0, SURFACE - floor.applyAsInt(x, z));
        }

        @Override
        public int highestSurface(int x, int z) {
            return Math.max(SURFACE, floor.applyAsInt(x, z));
        }
    }

    private static final int SIDE = 40;
    private static final int GROUND = 5;

    /**
     * An island of 40 by 40: a full floor in layer 0 but for a corner; a pier above the water at x 0 to 3; one
     * column whose lowest block is in the ground layer; and a cellar without a floor, cleared, under a lid.
     */
    private static Template isle() {
        List<TemplateBlock> blocks = new ArrayList<>();
        IBlockState brick = Blocks.STONEBRICK.getDefaultState();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE - 7; z++) {
                if (x < 4) {
                    blocks.add(new TemplateBlock(x, GROUND + 1, z, Blocks.PLANKS.getDefaultState(), null, false));
                } else if (x == 10 && z == 3) {
                    blocks.add(new TemplateBlock(x, GROUND, z, brick, null, false));
                } else if (x >= 20 && x < 24 && z >= 6 && z < 9) {
                    blocks.add(new TemplateBlock(x, 4, z, brick, null, false));
                } else {
                    blocks.add(new TemplateBlock(x, 0, z, brick, null, false));
                }
            }
        }
        blocks.add(new TemplateBlock(SIDE - 1, GROUND + 3, SIDE - 1, brick, null, false));
        Declarations declared = new Declarations(GROUND, VolumeSet.empty(), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.of(Box.between(20, 1, 6, 23, 3, 8)), VolumeSet.empty(), VolumeSet.empty());
        return new Template(ISLE, SIDE, 10, SIDE, TemplateBlocks.of(blocks), declared);
    }

    private static StructureTypeSpec.Builder island() {
        return StructureTypeSpec.builder().chance(1).spacing(0).island();
    }

    private static StructureType type(StructureTypeSpec.Builder spec, Rotation rotation) {
        return new StructureType(ISLE, spec.template(ISLE).build(), Collections.singletonList(isle()), EnumSet.of(rotation), Collections.<String>emptyList());
    }

    private static final CandidatePlanner PLANNER = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    private static Placement placed(Terrain sea, PlacementLedger ledger, StructureType type, Rotation rotation) {
        CandidatePlanner.Outcome o = PLANNER.evaluateTest(sea, ledger, type, -7, 13, rotation);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        return o.placement;
    }

    @Test
    void theGroundLayerIsLevelWithTheSeaAndTheDepthDecides() {
        StructureType type = type(island(), Rotation.NONE);
        FoundSpot fit = SiteMode.of(type, SiteModeTest.OPEN).fit(new Sea(), SiteModeTest.spot(type, true));
        assertNull(fit.reason, fit.detail);
        assertEquals(SURFACE - GROUND, fit.anchorY);
        Sea shallow = new Sea();
        shallow.floor = (x, z) -> x == 30 && z == 2 ? SURFACE - 5 : 40;
        assertNull(SiteMode.of(type, SiteModeTest.OPEN).fit(shallow, SiteModeTest.spot(type, true)).reason, "5 deep for 5 layers below the surface");
        shallow.floor = (x, z) -> x == 30 && z == 2 ? SURFACE - 4 : 40;
        FoundSpot refused = SiteMode.of(type, SiteModeTest.OPEN).fit(shallow, SiteModeTest.spot(type, true));
        assertEquals(RejectionReason.TERRAIN, refused.reason);
        assertTrue(refused.detail.contains("30 2 is 4 deep"), refused.detail);
        Sea coast = new Sea();
        // Under the pier's edge, where the island has no block at all: the whole footprint needs water.
        coast.floor = (x, z) -> x == 20 && z == SIDE - 2 ? SURFACE : 40;
        refused = SiteMode.of(type, SiteModeTest.OPEN).fit(coast, SiteModeTest.spot(type, true));
        assertEquals(RejectionReason.TERRAIN, refused.reason);
        assertTrue(refused.detail.contains("20 " + (SIDE - 2) + " has no open water"), refused.detail);
        StructureType chosen = type(island().waterDepth(2, 22), Rotation.NONE);
        assertNull(SiteMode.of(chosen, SiteModeTest.OPEN).fit(shallow, SiteModeTest.spot(chosen, true)).reason, "the author allows 2");
        Sea deep = new Sea();
        deep.floor = (x, z) -> x == 0 && z == 0 ? 39 : 40;
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(chosen, SiteModeTest.OPEN).fit(deep, SiteModeTest.spot(chosen, true)).reason);
        assertNull(SiteMode.of(type, SiteModeTest.OPEN).fit(deep, SiteModeTest.spot(type, true)).reason);
    }

    @Test
    void anIslandIsRefusedBeforeMoreLandIsMadeAndReadsTheCornersInFull() {
        StructureType type = type(island(), Rotation.NONE);
        Sea coast = new Sea();
        coast.floor = (x, z) -> x == 3 && z == 3 ? 70 : 40;
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, SiteModeTest.OPEN).fit(coast, SiteModeTest.spot(type, true)).reason);
        assertEquals(Collections.singleton("0 0"), coast.outlined);
        Sea open = new Sea();
        assertNull(SiteMode.of(type, SiteModeTest.OPEN).fit(open, SiteModeTest.spot(type, true)).reason);
        assertEquals(9, open.outlined.size());
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("0 0", "0 2", "2 0", "2 2")), open.asked);
    }

    /** What the fill must be, by the rule itself: under each column whose lowest block is at or below the ground layer, but for cleared cells. */
    private static Map<String, Boolean> expectedFill(Placement p, Sea sea) {
        Map<String, Boolean> cells = new HashMap<>();
        Template template = isle();
        TemplateTransform t = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        for (TemplateBlock b : template.blocks()) {
            if (b.y() > GROUND) {
                continue;
            }
            int x = t.worldX(b.x(), b.z());
            int z = t.worldZ(b.x(), b.z());
            for (int y = sea.floor.applyAsInt(x, z) + 1; y < p.anchorY() + b.y(); y++) {
                int layer = y - p.anchorY();
                if (!(b.x() >= 20 && b.x() < 24 && b.z() >= 6 && b.z() < 9 && layer >= 1 && layer <= 3)) {
                    cells.put(x + " " + y + " " + z, true);
                }
            }
        }
        return cells;
    }

    private static Sea uneven() {
        Sea sea = new Sea();
        sea.floor = (x, z) -> 30 + Math.floorMod(x * 7 + z * 13, 26) + (x == 5 && z == 20 ? 1 : 0);
        return sea;
    }

    @Test
    void theFillReachesFromEachColumnToTheFloorInEveryRotation() {
        for (Rotation rotation : Rotation.values()) {
            Sea sea = uneven();
            Placement p = placed(sea, LedgerTestAccess.ledgerForRequests(0), type(island(), rotation), rotation);
            assertEquals(StructureTypeSpec.PlacementMode.ISLAND, p.mode());
            Map<String, Boolean> cells = new HashMap<>();
            for (Part part : p.parts()) {
                Box area = part.area();
                BuiltBlocks.fill(p, isle(), area, column -> {
                    assertEquals(column.withinColumns(area), column, "inside its part");
                    for (int y = column.minY(); y <= column.maxY(); y++) {
                        assertNull(cells.put(column.minX() + " " + y + " " + column.minZ(), true), "each cell once");
                        assertTrue(p.terrainChangeSpace().contains(column.minX(), y, column.minZ()), "the fill is reserved");
                    }
                });
            }
            assertEquals(expectedFill(p, sea), cells, rotation.toString());
            assertTrue(p.terrainChangeSpace().boxes().size() <= p.parts().size() + 1, "one box for each part, and the clear space");
            assertTrue(p.foundation().isEmpty());
        }
    }

    @Test
    void theBlocksBelowAreCountedAsTheyAreFilled() {
        Sea sea = uneven();
        for (Rotation rotation : Rotation.values()) {
            StructureType type = type(island(), rotation);
            SiteMode.Spot spot = new SiteMode.Spot(SiteMode.of(type, SiteModeTest.OPEN), type, isle(), rotation, -7, 13, 0, false);
            FoundSpot fit = SiteMode.of(type, SiteModeTest.OPEN).fit(sea, spot);
            Placement p = placed(sea, LedgerTestAccess.ledgerForRequests(0), type, rotation);
            int filled = expectedFill(p, sea).size();
            assertEquals(filled, fit.blocksBeside(spot), rotation.toString());
            assertTrue(fit.reserved.size() > filled, "the reserved boxes hold open columns, cleared cells and sea floor too");
        }
    }

    @Test
    void aPartWritesTheFillThenTheTemplate() {
        Sea sea = uneven();
        Placement p = placed(sea, LedgerTestAccess.ledgerForRequests(0), type(island().islandFill(Blocks.PLANKS.getDefaultState()
                .withProperty(BlockPlanks.VARIANT, BlockPlanks.EnumType.ACACIA)), Rotation.CLOCKWISE_90), Rotation.CLOCKWISE_90);
        assertEquals("planks 4", p.island().block().getPath() + " " + p.island().metadata());
        IBlockState fill = BuiltBlocks.fillBlock(p);
        assertEquals(BlockPlanks.EnumType.ACACIA, fill.getValue(BlockPlanks.VARIANT));
        Map<String, IBlockState> world = new HashMap<>();
        for (Part part : p.parts()) {
            PartBuilder.writePart(p, isle(), Foundation.NONE, part.area(), new PartBuilder.Writes() {
                @Override
                public void clearSpaces(List<Box> boxes, Box area) {
                }

                @Override
                public void fill(Foundation.Fill f) {
                    throw new AssertionError("no foundation");
                }

                @Override
                public void add(Box column, IBlockState state) {
                    for (int y = column.minY(); y <= column.maxY(); y++) {
                        assertNull(world.put(column.minX() + " " + y + " " + column.minZ(), state));
                    }
                }

                @Override
                public void block(TemplateBlock b, TemplateTransform t) {
                    world.put(t.worldX(b.x(), b.z()) + " " + t.worldY(b.y()) + " " + t.worldZ(b.x(), b.z()), b.state());
                }
            });
        }
        Map<String, IBlockState> known = new HashMap<>();
        BuiltBlocks built = BuiltBlocks.of(isle(), p);
        Box all = built.columns();
        for (int cx = all.minX() >> 4; cx <= all.maxX() >> 4; cx++) {
            for (int cz = all.minZ() >> 4; cz <= all.maxZ() >> 4; cz++) {
                ChunkBlocks chunk = built.in(cx, cz);
                chunk.forEach((x, y, z, state) -> known.put(x + " " + y + " " + z, state));
            }
        }
        assertEquals(world, known, "the clash watch and the retry know the same blocks");
        assertEquals(expectedFill(p, sea).size() + isle().blocks().size(), known.size());
    }

    @Test
    void aPartGoesDownToTheFloorThatIsThere() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(island().waterDepth(5, 30), Rotation.NONE);
        Placement p = placed(new Sea(), ledger, type, Rotation.NONE);
        Part part = p.parts().get(0);
        int x = Math.max(p.anchorX(), part.area().minX()) + 6;
        int z = Math.max(p.anchorZ(), part.area().minZ()) + 1;
        Template template = isle();
        Sea same = new Sea();
        PartBuilder.Check check = PartBuilder.check(same, ledger, p, part, type, template, part.area());
        assertNull(check.reason, check.detail);
        assertTrue(check.extra.isEmpty(), "as planned");
        Sea deeper = new Sea();
        deeper.floor = (a, b) -> a == x && b == z ? 33 : 40;
        check = PartBuilder.check(deeper, ledger, p, part, type, template, part.area());
        assertNull(check.reason, check.detail);
        assertTrue(check.extra.contains(x, 34, z));
        assertFalse(p.terrainChangeSpace().contains(x, 34, z));
        assertNull(ledger.recordSeaFloor(p, check.island, check.extra));
        assertEquals(34, p.island().lowest(x, z));
        assertTrue(p.terrainChangeSpace().contains(x, 34, z));
        assertTrue(p.foundation().isEmpty(), "the fill is no foundation");
        deeper.floor = (a, b) -> a == x && b == z ? 31 : 40;
        check = PartBuilder.check(deeper, ledger, p, part, type, template, part.area());
        assertEquals("ground changed", check.reason);
        assertTrue(check.detail.contains("31 deep, outside 5 to 30"), check.detail);
        deeper.floor = (a, b) -> a == x && b == z ? SURFACE : 40;
        assertEquals("ground changed", PartBuilder.check(deeper, ledger, p, part, type, template, part.area()).reason, "filled up");
    }

    @Test
    void theFloorThatIsThereIsRecordedBeforeAPartIsWritten() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(island(), Rotation.NONE);
        Placement p = placed(new Sea(), ledger, type, Rotation.NONE);
        Part part = p.parts().get(0);
        Sea lower = new Sea();
        lower.floor = (a, b) -> 38;
        PartBuilder.Check check = PartBuilder.check(lower, ledger, p, part, type, isle(), part.area());
        PartBuilder builder = new PartBuilder(null, new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null);
        assertTrue(builder.recordGround(ledger, p, part, check));
        int[] columns = new int[2];
        BuiltBlocks.fill(p, isle(), p.structureSpace().bounds(), column -> {
            boolean here = column.minX() >= part.area().minX() && column.maxX() <= part.area().maxX() && column.minZ() >= part.area().minZ()
                    && column.maxZ() <= part.area().maxZ();
            if (column.minY() < p.anchorY()) {
                assertEquals(here ? 39 : 41, column.minY(), "the planned floor stays for the other parts");
                columns[here ? 0 : 1]++;
            }
        });
        assertTrue(columns[0] > 0 && columns[1] > 0);
    }

    @Test
    void aDeeperFloorThatReachesAnotherPlacementIsRefused() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(island(), Rotation.NONE);
        Placement p = placed(new Sea(), ledger, type, Rotation.NONE);
        Part part = p.parts().get(0);
        Box taken = Box.ofSize(p.anchorX(), 20, p.anchorZ(), 16, 11, 16);
        Placement below = ledger.reserve(new Candidate(new ResourceLocation("test:crypt"), ISLE, 0, taken.minX(), 20, taken.minZ(), Rotation.NONE,
                VolumeSet.of(taken), VolumeSet.empty(), Collections.<Box>emptyList(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED).underground(1, 1)).placement();
        assertNotNull(below, "deep below the fill there is room");
        int x = p.anchorX() + 5;
        Sea deeper = new Sea();
        deeper.floor = (a, b) -> a == x ? 25 : 40;
        PartBuilder.Check check = PartBuilder.check(deeper, ledger, p, part, type, isle(), part.area());
        assertNull(check.reason, check.detail);
        VolumeSet before = p.terrainChangeSpace();
        int lowest = p.island().lowest(x, p.anchorZ());
        String inTheWay = ledger.recordSeaFloor(p, check.island, check.extra);
        assertNotNull(inTheWay);
        assertTrue(inTheWay.contains(String.valueOf(below.id())), inTheWay);
        assertEquals(before.boxes(), p.terrainChangeSpace().boxes());
        assertEquals(lowest, p.island().lowest(x, p.anchorZ()), "nothing changes");
    }

    @Test
    void aMissingFillBlockStopsTheUnfinishedIsland() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(island(), Rotation.NONE);
        Placement p = placed(new Sea(), ledger, type, Rotation.NONE);
        LedgerTestAccess.setIsland(p, new IslandRecord(5, 255, new ResourceLocation("gone:marble"), 0, p.island().columns()));
        PartBuilder.Check check = PartBuilder.check(new Sea(), ledger, p, p.parts().get(0), type, isle(), p.parts().get(0).area());
        assertEquals("missing definition", check.reason);
        assertTrue(check.detail.contains("gone:marble"), check.detail);
    }
}
