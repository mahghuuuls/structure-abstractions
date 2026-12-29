package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.clash.FingerprintAccess;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.generation.FloorModeTest.Cells;
import com.mahghuuuls.structureabstractions.generation.FloorModeTest.Made;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLog;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

class CeilingModeTest {

    private static final ResourceLocation ID = new ResourceLocation("test:nest");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** A platform of 8 by 8 at layer 0 that hangs by four posts, which touch the ceiling at layer 3 in the columns 2 and 5. */
    private static StructureType nest(StructureTypeSpec.Builder spec) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                boolean post = (x == 2 || x == 5) && (z == 2 || z == 5);
                for (int y = 0; y < (post ? 4 : 1); y++) {
                    blocks.add(new TemplateBlock(x, y, z, Blocks.STONEBRICK.getDefaultState(), null, false));
                }
            }
        }
        // Saved air in the highest layer holds nothing.
        blocks.add(new TemplateBlock(4, 3, 2, Blocks.AIR.getDefaultState(), null, true));
        Template template = new Template(ID, 8, 4, 8, TemplateBlocks.of(blocks), Declarations.none());
        return new StructureType(ID, spec.template(ID).build(), Collections.singletonList(template), EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
    }

    private static StructureType nest(int minY, int maxY) {
        return nest(StructureTypeSpec.builder().ceiling(minY, maxY).maxGroundVariation(0));
    }

    private static FoundSpot fit(StructureType type, Cells land, int start) {
        Made made = new Made(true, land);
        SiteMode mode = SiteMode.of(type, made);
        return mode.fit(made, new SiteMode.Spot(mode, type, type.templates().get(0), Rotation.NONE, 0, 0, start, false));
    }

    /** Every anchor height the type gets over all starts; fails when one start is refused. */
    private static Set<Integer> heights(StructureType type, Cells land) {
        Set<Integer> found = new TreeSet<>();
        for (int start = 0; start < 128; start++) {
            FoundSpot spot = fit(type, land, start);
            assertNull(spot.reason, spot.detail);
            found.add(spot.anchorY);
        }
        return found;
    }

    private static OpenSpace.Cell hall(int y, int floor, int top) {
        return y > floor && y <= top ? OpenSpace.Cell.OPEN : null;
    }

    @Test
    void aNestHangsFromEveryCeilingOfItsRangeAndFromNothingElse() {
        assertSame(CeilingMode.INSTANCE, SiteMode.of(nest(6, 120), SiteModeTest.OPEN));
        Cells two = (x, y, z) -> hall(y, 30, 50) != null ? OpenSpace.Cell.OPEN : hall(y, 70, 90);
        assertEquals("[47, 87]", heights(nest(6, 120), two).toString(), "its highest layer is the highest free layer");
        assertEquals("[47]", heights(nest(6, 80), two).toString());
        assertEquals("[87]", heights(nest(80, 90), two).toString(), "the whole nest lies in the range");
        assertEquals(RejectionReason.TERRAIN, fit(nest(80, 89), two, 3).reason, "one layer too high");
        assertEquals(RejectionReason.TERRAIN, fit(nest(6, 120), (x, y, z) -> hall(y, 30, 122), 0).reason, "bedrock is no rock");
        assertEquals(RejectionReason.INVALID, fit(nest(122, 126), two, 0).reason);
    }

    @Test
    void everyTouchingColumnNeedsNaturalRock() {
        for (OpenSpace.Cell bad : new OpenSpace.Cell[] {OpenSpace.Cell.OTHER, OpenSpace.Cell.LOOSE, OpenSpace.Cell.OPEN}) {
            FoundSpot spot = fit(nest(40, 50), (x, y, z) -> x == 5 && z == 2 && y == 51 ? bad : hall(y, 30, 50), 7);
            assertEquals(RejectionReason.TERRAIN, spot.reason, bad.name());
        }
        assertNull(fit(nest(40, 50), (x, y, z) -> x == 4 && z == 2 && y == 51 ? OpenSpace.Cell.OTHER : hall(y, 30, 50), 7).reason, "glowstone beside a post");
        assertNull(fit(nest(40, 50), (x, y, z) -> x == 4 && z == 2 && y > 50 && y < 60 ? OpenSpace.Cell.OPEN : hall(y, 30, 50), 7).reason, "a hole beside a post");
        FoundSpot sand = fit(nest(40, 50), (x, y, z) -> x == 4 && z == 2 && y == 51 ? OpenSpace.Cell.LOOSE : hall(y, 30, 50), 7);
        assertEquals(RejectionReason.TERRAIN, sand.reason, "gravel over the platform falls on it");
    }

    @Test
    void theSpaceAndTheFreeDistanceBelowAreOpen() {
        assertNull(fit(nest(47, 50), (x, y, z) -> hall(y, 42, 50), 0).reason, "4 free blocks");
        assertEquals(RejectionReason.TERRAIN, fit(nest(47, 50), (x, y, z) -> hall(y, 43, 50), 0).reason);
        assertNull(fit(nest(StructureTypeSpec.builder().ceiling(47, 50).maxGroundVariation(0).ceilingFreeDistance(1)), (x, y, z) -> hall(y, 45, 50), 0).reason);
        assertEquals(RejectionReason.TERRAIN, fit(nest(47, 50), (x, y, z) -> x == 0 && z == 7 && y == 49 ? null : hall(y, 30, 50), 0).reason,
                "rock between the platform and the ceiling");
        // A lava sea at the free distance, one block nearer, and one farther.
        for (int top : new int[] {42, 43}) {
            FoundSpot spot = fit(nest(47, 50), (x, y, z) -> y > 20 && y <= top ? OpenSpace.Cell.LAVA : hall(y, 20, 50), 0);
            assertEquals(top == 43 ? RejectionReason.LIQUID : null, spot.reason, spot.detail);
        }
    }

    @Test
    void aLiquidBesideOrAboveTheNestRefusesIt() {
        for (int[] at : new int[][] {{8, 47, 3}, {-1, 50, -1}, {4, 51, 4}}) {
            Cells land = (x, y, z) -> x == at[0] && y == at[1] && z == at[2] ? OpenSpace.Cell.LAVA : hall(y, 30, 50);
            FoundSpot spot = fit(nest(40, 50), land, 7);
            assertEquals(RejectionReason.LIQUID, spot.reason, Arrays.toString(at) + " " + spot.detail);
            assertTrue(spot.detail.contains(at[0] + " " + at[1] + " " + at[2]), spot.detail);
        }
        assertNull(fit(nest(40, 50), (x, y, z) -> x == 9 && y == 48 ? OpenSpace.Cell.LAVA : hall(y, 30, 50), 7).reason, "2 blocks away");
    }

    @Test
    void anotherHeightIsTakenWhereTheFirstIsRefused() {
        Cells lavaAbove = (x, y, z) -> x == 8 && y == 88 ? OpenSpace.Cell.LAVA : hall(y, 30, 50) != null ? OpenSpace.Cell.OPEN : hall(y, 70, 90);
        assertEquals("[47]", heights(nest(6, 120), lavaAbove).toString());
    }

    @Test
    void aPartAsksItsOwnColumnsAgainAndNamesWhatChanged() {
        StructureType type = nest(40, 50);
        Cells land = (x, y, z) -> hall(y, 30, 50);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        // The nest covers x 20 to 27 and hangs by posts at x 22 and 25; a new part begins at x 24.
        Placement p = planner.evaluateTest(new Made(true, land), ledger, type, 20, 12, Rotation.NONE).placement;
        assertEquals("20 47 12", p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        Part west = p.part(0, 0);
        Part east = p.part(1, 0);
        for (Part part : new Part[] {west, east}) {
            assertNull(PartBuilder.check(new Made(true, land), ledger, p, part, type, type.templates().get(0), part.area()).reason);
        }
        Object[][] changes = {{25, 51, 14, OpenSpace.Cell.OTHER, "no natural rock"}, {26, 48, 13, OpenSpace.Cell.OTHER, "not free"},
                {26, 47, 13, OpenSpace.Cell.WATER, "liquid"}, {28, 47, 13, OpenSpace.Cell.LAVA, "liquid"}, {26, 51, 13, OpenSpace.Cell.LOOSE, "loose ground"}};
        for (Object[] c : changes) {
            Cells changed = (x, y, z) -> x == (int) c[0] && y == (int) c[1] && z == (int) c[2] ? (OpenSpace.Cell) c[3] : land.at(x, y, z);
            PartBuilder.Check there = PartBuilder.check(new Made(true, changed), ledger, p, east, type, type.templates().get(0), east.area());
            assertEquals("ground changed", there.reason, Arrays.toString(c));
            assertTrue(there.detail.contains((String) c[4]) && there.detail.contains(c[0] + " "), Arrays.toString(c) + " " + there.detail);
            assertNull(PartBuilder.check(new Made(true, changed), ledger, p, west, type, type.templates().get(0), west.area()).reason, "the other part is not touched");
        }
    }

    private static StructureType uneven(int variation) {
        return nest(StructureTypeSpec.builder().ceiling(40, 60).maxGroundVariation(variation));
    }

    /** A hall whose ceiling lies at y 51, but higher by {@code more} in the column 5 2 of the nest at the anchor. */
    private static Cells higherOverOnePost(int anchorX, int anchorZ, int more) {
        return (x, y, z) -> hall(y, 30, x == anchorX + 5 && z == anchorZ + 2 ? 50 + more : 50);
    }

    private static Map<String, String> cells(SiteWork work) {
        Map<String, String> cells = new java.util.TreeMap<>();
        work.in(Box.between(-999, 0, -999, 999, 0, 999), (box, state) -> {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                assertNull(cells.put(box.minX() + " " + y + " " + box.minZ(), state.getBlock().getRegistryName().getPath()));
            }
        });
        return cells;
    }

    @Test
    void theGapUnderAnUnevenCeilingIsFilledUpToTheVariation() {
        FoundSpot three = fit(uneven(3), higherOverOnePost(0, 0, 3), 7);
        assertNull(three.reason, three.detail);
        assertEquals(47, three.anchorY);
        assertEquals("{5 51 2=stonebrick, 5 52 2=stonebrick, 5 53 2=stonebrick}", cells(three.work).toString());
        assertEquals(4 * 3, three.reserved.size(), "the most that can be needed over each post");
        for (int[] post : new int[][] {{2, 2}, {2, 5}, {5, 2}, {5, 5}}) {
            assertTrue(three.reserved.contains(post[0], 51, post[1]) && three.reserved.contains(post[0], 53, post[1]));
        }
        StructureType type = uneven(3);
        SiteMode.Spot spot = new SiteMode.Spot(CeilingMode.INSTANCE, type, type.templates().get(0), Rotation.NONE, 0, 0, 7, false);
        assertEquals(3, three.blocksBeside(spot), "a request counts the fill, not the reservation");
        assertEquals(RejectionReason.TERRAIN, fit(uneven(3), higherOverOnePost(0, 0, 4), 7).reason);
        assertTrue(fit(nest(40, 60), higherOverOnePost(0, 0, 0), 7).reserved.isEmpty());
    }

    @Test
    void itHangsAsHighAsItCan() {
        assertEquals("[47]", heights(uneven(3), (x, y, z) -> hall(y, 20, 50)).toString(), "a lower height would fit too, on longer posts");
        Cells lava = (x, y, z) -> x == 8 && y == 51 ? OpenSpace.Cell.LAVA : hall(y, 20, 50);
        assertEquals("[46]", heights(uneven(3), lava).toString(), "one height lower keeps away from lava");
    }

    @Test
    void theFillNeverReachesTheTopOfTheLand() {
        int height = new Made(true, (x, y, z) -> null).usableHeight();
        FoundSpot high = fit(nest(StructureTypeSpec.builder().ceiling(40, height).maxGroundVariation(3)), (x, y, z) -> hall(y, 20, height - 3), 7);
        assertNull(high.reason, high.detail);
        assertEquals(height - 3, high.anchorY + 3, "one block of rock is left above the nest");
        assertTrue(high.reserved.isEmpty() || high.reserved.bounds().maxY() < height - 1, high.reserved.toString());
    }

    @Test
    void whatLiesInTheGapIsNoRock() {
        Cells lava = (x, y, z) -> x == 5 && z == 2 && y == 52 ? OpenSpace.Cell.LAVA : higherOverOnePost(0, 0, 3).at(x, y, z);
        assertEquals(RejectionReason.LIQUID, fit(uneven(3), lava, 7).reason);
        for (OpenSpace.Cell bad : new OpenSpace.Cell[] {OpenSpace.Cell.OTHER, OpenSpace.Cell.LOOSE}) {
            Cells in = (x, y, z) -> x == 5 && z == 2 && y == 53 ? bad : higherOverOnePost(0, 0, 3).at(x, y, z);
            assertEquals(RejectionReason.TERRAIN, fit(uneven(3), in, 7).reason, bad.name());
        }
    }

    private static Placement placed(Cells land, PlacementLedger ledger, StructureType type, Rotation rotation) {
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        CandidatePlanner.Outcome o = planner.evaluateTest(new Made(true, land), ledger, type, 12, 12, rotation);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        return o.placement;
    }

    private static PartBuilder.Check check(Cells land, PlacementLedger ledger, Placement p, Part part, StructureType type) {
        return PartBuilder.check(new Made(true, land), ledger, p, part, type, type.templates().get(0), part.area());
    }

    @Test
    void aPartFillsTheGapThatIsReallyThere() {
        StructureType type = uneven(3);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Placement p = placed((x, y, z) -> hall(y, 30, 50), ledger, type, Rotation.NONE);
        assertEquals("12 47 12", p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        assertTrue(p.work().isEmpty(), "the plan saw a flat ceiling");
        Part part = p.part(0, 0);
        assertNotNull(part);
        assertTrue(part.area().contains(17, 0, 14), part.area().toString());
        PartBuilder.Check two = check(higherOverOnePost(12, 12, 2), ledger, p, part, type);
        assertNull(two.reason, two.detail);
        assertNull(ledger.recordWork(p, part.area(), two.work));
        assertEquals("{17 51 14=stonebrick, 17 52 14=stonebrick}", cells(p.work()).toString());
        assertNull(ledger.recordWork(p, part.area(), check(higherOverOnePost(12, 12, 1), ledger, p, part, type).work));
        assertEquals("{17 51 14=stonebrick}", cells(p.work()).toString(), "a second check replaces the first");
        PartBuilder.Check five = check(higherOverOnePost(12, 12, 5), ledger, p, part, type);
        assertEquals("ground changed", five.reason);
        SiteWork high = new SiteWork();
        high.add(17, 14, 51, 54, Blocks.STONEBRICK.getDefaultState());
        assertNotNull(ledger.recordWork(p, part.area(), high), "a cell outside the reservation is refused");
        assertEquals("{17 51 14=stonebrick}", cells(p.work()).toString());
    }

    @Test
    void aFortressIsKeptOutOfTheFreeDistanceAndStopsNoNestThatHangsAlready() {
        StructureType type = nest(StructureTypeSpec.builder().ceiling(20, 110).ceilingFreeDistance(12).maxGroundVariation(0));
        Cells land = (x, y, z) -> hall(y, 30, 60);
        for (int top : new int[] {44, 45}) {
            // The nest lies at y 57 and needs y 45 to 56 free.
            Made made = new Made(true, land);
            Box fortress = Box.between(12, 32, 12, 14, top, 30);
            made.pieces.add(new VanillaStructureIndex.Piece("Fortress", "NeBS", fortress, VanillaStructureIndex.counted("Fortress", "NeBS", fortress, 255)));
            CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
            CandidatePlanner.Outcome o = planner.evaluateTest(made, LedgerTestAccess.ledgerForRequests(0), type, 12, 12, Rotation.NONE);
            assertEquals(top == 45 ? RejectionReason.VANILLA : null, o.reason, "a fortress up to y " + top);
        }
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Placement p = placed(land, ledger, type, Rotation.NONE);
        assertEquals(57, p.anchorY());
        Cells bridge = (x, y, z) -> y <= 50 && y > 30 ? OpenSpace.Cell.OTHER : hall(y, 30, 60);
        for (Part part : p.parts()) {
            assertNull(check(bridge, ledger, p, part, type).reason, "a bridge that came after the nest was planned");
        }
        assertEquals("ground changed", check((x, y, z) -> y == 57 ? OpenSpace.Cell.OTHER : hall(y, 30, 60), ledger, p, p.parts().get(0), type).reason);
    }

    @Test
    void theFillIsWrittenWatchedAndProvedInEveryRotation() {
        for (Rotation rotation : EnumSet.allOf(Rotation.class)) {
            List<TemplateBlock> blocks = new ArrayList<>();
            for (int x = 0; x < 20; x++) {
                for (int z = 0; z < 8; z++) {
                    // A beam along x turns with the structure.
                    IBlockState beam = Blocks.LOG.getDefaultState().withProperty(BlockLog.LOG_AXIS, BlockLog.EnumAxis.X);
                    blocks.add(new TemplateBlock(x, 0, z, z == 3 ? beam : Blocks.STONEBRICK.getDefaultState(), null, false));
                }
            }
            Template roof = new Template(ID, 20, 1, 8, TemplateBlocks.of(blocks), Declarations.none());
            StructureType type = new StructureType(ID, StructureTypeSpec.builder().ceiling(40, 60).maxGroundVariation(4).template(ID).build(),
                    Collections.singletonList(roof), EnumSet.of(rotation), Collections.<String>emptyList());
            Cells wavy = (x, y, z) -> hall(y, 30, 50 + Math.floorMod(x * 3 + z, 5));
            Placement p = placed(wavy, LedgerTestAccess.ledgerForRequests(0), type, rotation);
            assertEquals(50, p.anchorY());
            Map<String, IBlockState> world = new HashMap<>();
            for (Part part : p.parts()) {
                PartBuilder.writePart(p, roof, Foundation.NONE, part.area(), new PartBuilder.Writes() {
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
                        assertNull(world.put(t.worldX(b.x(), b.z()) + " " + t.worldY(b.y()) + " " + t.worldZ(b.x(), b.z()), b.state().withRotation(Rotations.toMinecraft(rotation))));
                    }
                });
            }
            Box extent = p.structureSpace().bounds();
            int expected = 0;
            for (int x = extent.minX(); x <= extent.maxX(); x++) {
                for (int z = extent.minZ(); z <= extent.maxZ(); z++) {
                    for (int y = 50; y <= 50 + Math.floorMod(x * 3 + z, 5); y++) {
                        assertTrue(world.containsKey(x + " " + y + " " + z), x + " " + y + " " + z + " joins the ceiling");
                        expected++;
                    }
                }
            }
            assertEquals(expected, world.size(), "and nothing else is written");
            Map<String, IBlockState> known = new HashMap<>();
            BuiltBlocks built = BuiltBlocks.of(roof, p);
            for (int cx = built.columns().minX() >> 4; cx <= built.columns().maxX() >> 4; cx++) {
                for (int cz = built.columns().minZ() >> 4; cz <= built.columns().maxZ() >> 4; cz++) {
                    ChunkBlocks chunk = built.in(cx, cz);
                    chunk.forEach((x, y, z, state) -> known.put(x + " " + y + " " + z, state));
                }
            }
            assertEquals(world, known, "the clash watch and the retry know the same blocks");
            BlockLog.EnumAxis along = extent.sizeX() > extent.sizeZ() ? BlockLog.EnumAxis.X : BlockLog.EnumAxis.Z;
            int beams = 0;
            for (Map.Entry<String, IBlockState> cell : world.entrySet()) {
                if (cell.getValue().getBlock() == Blocks.LOG) {
                    assertEquals(along, cell.getValue().getValue(BlockLog.LOG_AXIS), cell.getKey());
                    beams += cell.getKey().contains(" 50 ") ? 0 : 1;
                }
            }
            assertTrue(beams > 0, "beams in the fill");
            FingerprintAccess.World finished = (x, y, z) -> world.getOrDefault(x + " " + y + " " + z, Blocks.NETHERRACK.getDefaultState());
            assertEquals(0, FingerprintAccess.clashes(built, finished, finished));
            for (String cell : new String[] {" 50 ", " 51 "}) {
                String broken = world.keySet().stream().filter(k -> k.contains(cell)).findFirst().get();
                assertEquals(1, FingerprintAccess.clashes(built, finished, (x, y, z) -> broken.equals(x + " " + y + " " + z) ? Blocks.GOLD_BLOCK.getDefaultState()
                        : finished.at(x, y, z)), "a block of another mod at " + broken);
            }
            assertNull(changed(roof, p, world));
            String fill = world.keySet().stream().filter(k -> !k.contains(" 50 ")).findFirst().get();
            world.remove(fill);
            assertTrue(changed(roof, p, world).contains(fill), "a missing block of the fill is seen");
        }
    }

    private static String changed(Template template, Placement p, Map<String, IBlockState> world) {
        return BuiltBlocks.changed(template, p, template.blocks().size(), at -> true, new BuiltBlocks.Blocks() {
            @Override
            public Block at(BlockPos pos) {
                return world.getOrDefault(pos.getX() + " " + pos.getY() + " " + pos.getZ(), Blocks.NETHERRACK.getDefaultState()).getBlock();
            }

            @Override
            public boolean air(BlockPos pos) {
                return false;
            }
        });
    }
}
