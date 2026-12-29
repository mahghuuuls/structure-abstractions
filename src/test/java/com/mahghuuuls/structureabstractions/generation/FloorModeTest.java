package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;

/** Structures on a floor below rock: in a dimension with a roof, and in a cave. */
class FloorModeTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** What a test puts into the rock. */
    interface Cells {
        OpenSpace.Cell at(int x, int y, int z);
    }

    /** Rock from bedrock to bedrock with what a test puts into it; with a roof at y 123 to 127, or land that ends at y 64 under the open sky. */
    static final class Made extends SiteModeTest.Land {
        final boolean roof;
        final Cells cells;

        Made(boolean roof, Cells cells) {
            this.roof = roof;
            this.cells = cells;
        }

        @Override
        public boolean roofed() {
            return roof;
        }

        @Override
        public int usableHeight() {
            return roof ? 123 : 256;
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            if (y < 0 || y > (roof ? 127 : 64)) {
                return OpenSpace.Cell.OPEN;
            }
            if (y < 5 || y > 122) {
                return OpenSpace.Cell.OTHER;
            }
            OpenSpace.Cell made = cells.at(x, y, z);
            return made == null ? OpenSpace.Cell.ROCK : made;
        }

        private GroundRule.Kind kind(int x, int y, int z) {
            switch (cell(x, y, z)) {
                case ROCK:
                case OTHER:
                    return GroundRule.Kind.GROUND;
                case LOOSE:
                    return GroundRule.Kind.FALLING;
                default:
                    return GroundRule.Kind.PASSED_OVER;
            }
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            return GroundRule.groundBelow(at -> kind(x, at, z), y, limit);
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return cell(x, y, z) == OpenSpace.Cell.OPEN;
        }
    }

    /** Open space from {@code floor + 1} to {@code top}. */
    private static OpenSpace.Cell hall(int y, int floor, int top) {
        return y > floor && y <= top ? OpenSpace.Cell.OPEN : null;
    }

    /** A floor of stone bricks that keeps 8 blocks of height as its structure space. */
    private static StructureType type(StructureTypeSpec.Builder spec, int side) {
        VolumeSet space = VolumeSet.of(Box.between(0, 0, 0, side - 1, 7, side - 1));
        return SiteModeTest.type(spec, side, new Declarations(0, space, Collections.emptyList(), Collections.emptyList(), VolumeSet.empty(), VolumeSet.empty(),
                VolumeSet.empty()));
    }

    private static StructureType ground(int side) {
        return type(StructureTypeSpec.builder().maxGroundVariation(3).foundationDepth(4), side);
    }

    private static StructureType cave(int minY, int maxY) {
        return type(StructureTypeSpec.builder().caveFloor(minY, maxY).maxGroundVariation(3).foundationDepth(4), 8);
    }

    private static FoundSpot fit(StructureType type, Made land, int start) {
        SiteMode mode = SiteMode.of(type, land);
        return mode.fit(land, new SiteMode.Spot(mode, type, type.templates().get(0), Rotation.NONE, 0, 0, start, false));
    }

    /** Every anchor height the type gets over all starts; fails when one start is refused. */
    private static Set<Integer> heights(StructureType type, Made land) {
        Set<Integer> found = new TreeSet<>();
        for (int start = 0; start < 256; start++) {
            FoundSpot fit = fit(type, land, start);
            assertNull(fit.reason, fit.detail);
            found.add(fit.anchorY);
        }
        return found;
    }

    @Test
    void theLandDecidesWhichRulesAGroundTypeFollows() {
        assertSame(SurfaceMode.INSTANCE, SiteMode.of(ground(8), new Made(false, (x, y, z) -> null)));
        assertSame(FloorMode.GROUND, SiteMode.of(ground(8), new Made(true, (x, y, z) -> null)));
        assertSame(FloorMode.CAVE, SiteMode.of(cave(6, 60), new Made(true, (x, y, z) -> null)));
    }

    @Test
    void groundBelowARoofIsEveryFloorAndNeverTheRoofItself() {
        // The land above the roof is open too, up to the build height.
        Made two = new Made(true, (x, y, z) -> hall(y, 40, 60) != null ? OpenSpace.Cell.OPEN : hall(y, 80, 100));
        Set<Integer> found = heights(ground(8), two);
        assertEquals("[40, 80]", found.toString());
        FoundSpot none = fit(ground(8), new Made(true, (x, y, z) -> null), 0);
        assertEquals(RejectionReason.TERRAIN, none.reason, "no floor below the roof, and the roof is none");
        assertTrue(none.detail.contains("column at"), none.detail);
        // An author's heights leave one of the two.
        StructureType low = type(StructureTypeSpec.builder().groundHeights(30, 50).maxGroundVariation(3), 8);
        for (int start = 0; start < 21; start++) {
            assertEquals(40, fit(low, two, start).anchorY);
        }
    }

    @Test
    void theHallMustBeAsHighAsTheStructure() {
        assertNull(fit(ground(8), new Made(true, (x, y, z) -> hall(y, 40, 47)), 0).reason, "the template is 8 high and its lowest layer is the floor");
        assertEquals(RejectionReason.TERRAIN, fit(ground(8), new Made(true, (x, y, z) -> hall(y, 40, 46)), 0).reason);
    }

    @Test
    void aSingleLayerIsNotSetIntoSolidRock() {
        StructureType pad = SiteModeTest.type(StructureTypeSpec.builder(), 8, Declarations.none());
        assertEquals(RejectionReason.TERRAIN, fit(pad, new Made(true, (x, y, z) -> null), 0).reason);
        assertEquals(40, fit(pad, new Made(true, (x, y, z) -> hall(y, 40, 41)), 0).anchorY);
    }

    @Test
    void theFloorIsAsUnevenAsAllowedAndTheStructureStandsOnItsHighestGround() {
        Made step = new Made(true, (x, y, z) -> hall(y, x < 4 ? 40 : 43, 70));
        FoundSpot fit = fit(ground(8), step, 0);
        assertEquals(43, fit.anchorY);
        assertEquals(2 * 4 * 8, fit.blocksBeside(new SiteMode.Spot(FloorMode.GROUND, ground(8), ground(8).templates().get(0), Rotation.NONE, 0, 0, 0, false)),
                "the stonebrick floor at y 43 has 2 blocks of foundation below it over half its columns");
        assertEquals(RejectionReason.TERRAIN, fit(ground(8), new Made(true, (x, y, z) -> hall(y, x < 4 ? 39 : 43, 70)), 0).reason);
    }

    @Test
    void aFloorIsNaturalGroundThatStaysWhereItIs() {
        Cells glowing = (x, y, z) -> x == 5 && z == 5 && y == 40 ? OpenSpace.Cell.OTHER : hall(y, 40, 60);
        assertEquals(RejectionReason.TERRAIN, fit(ground(8), new Made(true, glowing), 0).reason, "glowstone or bricks in the floor");
        Cells gravel = (x, y, z) -> y >= 38 && y <= 40 ? OpenSpace.Cell.LOOSE : hall(y, 40, 60);
        assertEquals(40, fit(ground(8), new Made(true, gravel), 0).anchorY, "gravel on rock");
        Cells hanging = (x, y, z) -> y >= 38 && y <= 40 ? OpenSpace.Cell.LOOSE : y == 37 && x == 2 ? OpenSpace.Cell.OPEN : hall(y, 40, 60);
        assertEquals(RejectionReason.TERRAIN, fit(ground(8), new Made(true, hanging), 0).reason, "gravel over a hole");
        // The hole lies far below every height the type reads for itself.
        for (boolean hole : new boolean[] {false, true}) {
            Cells deep = (x, y, z) -> y >= 20 && y <= 40 ? OpenSpace.Cell.LOOSE : hole && y == 19 && x == 2 ? OpenSpace.Cell.OPEN : hall(y, 40, 57);
            assertEquals(hole ? RejectionReason.TERRAIN : null, fit(cave(40, 40), new Made(false, deep), 0).reason, "20 blocks of gravel, a hole below them: " + hole);
        }
        // Another floor is taken when that gravel hangs.
        for (boolean hole : new boolean[] {false, true}) {
            Cells two = (x, y, z) -> y >= 20 && y <= 40 ? OpenSpace.Cell.LOOSE : hole && y == 19 && x == 2 ? OpenSpace.Cell.OPEN
                    : y > 50 ? hall(y, 55, 62) : hall(y, 40, 47);
            assertEquals(hole ? Collections.singleton(55) : new TreeSet<>(Arrays.asList(40, 55)), heights(cave(40, 60), new Made(false, two)), "hole " + hole);
        }
        // A column without a floor block is not asked for its foundation, only for its ground.
        StructureType whole = cave(40, 40);
        Template t = whole.templates().get(0);
        List<TemplateBlock> blocks = new ArrayList<>();
        for (TemplateBlock block : t.blocks()) {
            if (block.x() != 2) {
                blocks.add(block);
            }
        }
        StructureType open = new StructureType(whole.id(), whole.spec(), Collections.singletonList(new Template(t.id(), 8, 8, 8, TemplateBlocks.of(blocks),
                t.declarations())), whole.rotations(), Collections.emptyList());
        for (boolean hole : new boolean[] {false, true}) {
            Cells deep = (x, y, z) -> y >= 20 && y <= 40 ? OpenSpace.Cell.LOOSE : hole && y == 19 && x == 2 ? OpenSpace.Cell.OPEN : hall(y, 40, 57);
            assertEquals(hole ? RejectionReason.TERRAIN : null, fit(open, new Made(false, deep), 0).reason, "no floor block over the hole: " + hole);
        }
    }

    @Test
    void aFloorDeeperThanTheFoundationRefusesTheSpot() {
        Cells step = (x, y, z) -> hall(y, x < 4 ? 40 : 37, 60);
        for (int depth : new int[] {3, 1}) {
            StructureType type = type(StructureTypeSpec.builder().maxGroundVariation(3).foundationDepth(depth), 8);
            FoundSpot fit = fit(type, new Made(true, step), 0);
            assertEquals(depth == 3 ? null : RejectionReason.TERRAIN, fit.reason, "foundation of " + depth + ": " + fit.detail);
        }
    }

    @Test
    void looseGroundThatHangsAboveFallsInAndRefusesTheSpot() {
        // The vein lies above every height the type reads for itself, with open space or water between.
        for (OpenSpace.Cell between : new OpenSpace.Cell[] {OpenSpace.Cell.OPEN, OpenSpace.Cell.LAVA}) {
            Cells vein = (x, y, z) -> x == 6 && z == 6 && y == 58 ? OpenSpace.Cell.LOOSE : x == 6 && z == 6 && y == 57 ? between : hall(y, 40, 57);
            FoundSpot fit = fit(cave(40, 40), new Made(false, vein), 0);
            assertEquals(RejectionReason.TERRAIN, fit.reason);
            assertTrue(fit.detail.contains("column at 6 6 has loose ground above"), fit.detail);
        }
        assertEquals(RejectionReason.TERRAIN, fit(ground(8), new Made(true, (x, y, z) -> y == 61 ? OpenSpace.Cell.LOOSE : hall(y, 40, 60)), 0).reason);
        // Gravel over rock stays.
        assertNull(fit(cave(40, 40), new Made(false, (x, y, z) -> y == 59 ? OpenSpace.Cell.LOOSE : hall(y, 40, 57)), 0).reason);
        // Gravel in the wall that a clear space would dig out.
        Cells wall = (x, y, z) -> x < 4 ? hall(y, 40, 57) : x == 6 && y == 43 ? OpenSpace.Cell.LOOSE : null;
        assertEquals(RejectionReason.TERRAIN, fit(cave(40, 40), new Made(false, wall), 0).reason);
    }

    @Test
    void lavaKeepsOneBlockAwayBesideAndBelow() {
        for (int[] at : new int[][] {{8, 41, 3}, {-1, 45, -1}, {4, 39, 4}, {8, 39, 8}}) {
            Cells lava = (x, y, z) -> x == at[0] && y == at[1] && z == at[2] ? OpenSpace.Cell.LAVA : hall(y, 40, 60);
            FoundSpot fit = fit(ground(8), new Made(true, lava), 0);
            assertEquals(RejectionReason.LIQUID, fit.reason, java.util.Arrays.toString(at) + " " + fit.detail);
            assertTrue(fit.detail.contains(at[0] + " " + at[1] + " " + at[2]), fit.detail);
        }
        for (int[] at : new int[][] {{9, 41, 3}, {4, 38, 4}}) {
            assertNull(fit(ground(8), new Made(true, (x, y, z) -> x == at[0] && y == at[1] && z == at[2] ? OpenSpace.Cell.LAVA : hall(y, 40, 60)), 0).reason,
                    "2 blocks away");
        }
        FoundSpot sea = fit(ground(8), new Made(true, (x, y, z) -> y > 24 && y <= 31 ? OpenSpace.Cell.LAVA : hall(y, 31, 60)), 0);
        assertEquals(RejectionReason.LIQUID, sea.reason, "the floor of a lava sea: only the lava is in the way");
    }

    @Test
    void lavaInADipUnderAHoleInTheFloorRefusesTheSpot() {
        // The template has no floor at 4 4, so nothing is filled there; the lava lies 2 blocks below it, on the ground.
        StructureType whole = ground(8);
        Template t = whole.templates().get(0);
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                if (x != 4 || z != 4) {
                    blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
                }
            }
        }
        StructureType type = new StructureType(whole.id(), whole.spec(), Collections.singletonList(new Template(t.id(), 8, 8, 8, TemplateBlocks.of(blocks), t.declarations())),
                EnumSet.of(Rotation.NONE), Collections.<String>emptyList());
        Cells dip = (x, y, z) -> x == 4 && z == 4 && y > 37 && y <= 60 ? y == 38 ? OpenSpace.Cell.LAVA : OpenSpace.Cell.OPEN : hall(y, 40, 60);
        assertEquals(RejectionReason.LIQUID, fit(type, new Made(true, dip), 0).reason);
        assertNull(fit(type, new Made(true, (x, y, z) -> dip.at(x, y, z) == OpenSpace.Cell.LAVA ? OpenSpace.Cell.OPEN : dip.at(x, y, z)), 0).reason, "the dip without lava");
    }

    @Test
    void anotherHeightIsTakenWhereLavaRefusesTheFirst() {
        Made land = new Made(true, (x, y, z) -> x == 8 && y == 42 ? OpenSpace.Cell.LAVA : hall(y, 40, 60) != null ? OpenSpace.Cell.OPEN : hall(y, 80, 100));
        assertEquals("[80]", heights(ground(8), land).toString());
        Made inside = new Made(true, (x, y, z) -> x == 3 && z == 3 && y == 41 ? OpenSpace.Cell.LAVA : hall(y, 40, 60) != null ? OpenSpace.Cell.OPEN : hall(y, 80, 100));
        assertEquals("[80]", heights(ground(8), inside).toString(), "lava on the floor of the first hall");
    }

    @Test
    void aCaveFloorNeedsHalfOfItsColumnsFreeAndNaturalRockInTheOthers() {
        assertNull(fit(cave(6, 60), new Made(false, (x, y, z) -> x < 4 ? hall(y, 30, 50) : null), 0).reason, "half of the columns are rock");
        FoundSpot narrow = fit(cave(30, 30), new Made(false, (x, y, z) -> x < 4 && !(x == 0 && z == 0) ? hall(y, 30, 50) : null), 0);
        assertEquals(RejectionReason.TERRAIN, narrow.reason);
        assertTrue(narrow.detail.contains("less than half"), narrow.detail);
        Cells bricks = (x, y, z) -> x < 4 ? hall(y, 30, 50) : x == 6 && z == 6 && y == 33 ? OpenSpace.Cell.OTHER : null;
        assertEquals(RejectionReason.TERRAIN, fit(cave(30, 30), new Made(false, bricks), 0).reason, "a dungeon wall in the rock");
    }

    @Test
    void aPartOfACaveFloorMayLieInRockCompletely() {
        // Population areas start at 8: columns 4 to 7 are one part and 8 to 11 the other, which is rock from floor to roof.
        Terrain land = new Made(false, (x, y, z) -> x < 8 ? hall(y, 30, 50) : null);
        StructureType type = cave(30, 30);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        CandidatePlanner.Outcome o = planner.evaluateTest(land, ledger, type, 4, 12, Rotation.NONE);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        assertEquals(2, o.placement.parts().size());
        // The server stops before the second part, whose columns are the ones that are not free.
        for (PlacementLedger run : new PlacementLedger[] {ledger, LedgerTestAccess.reloaded(ledger)}) {
            Placement p = run.all().iterator().next();
            for (Part part : p.parts()) {
                assertNull(PartBuilder.check(land, run, p, part, type, type.templates().get(0), part.area()).reason, part.area().toString());
            }
        }
    }

    @Test
    void aCellarIsDugIntoNaturalRockOnly() {
        VolumeSet space = VolumeSet.of(Box.between(0, 0, 0, 7, 7, 7));
        Declarations deep = new Declarations(3, space, Collections.emptyList(), Collections.emptyList(), VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        StructureType camp = SiteModeTest.type(StructureTypeSpec.builder().caveFloor(30, 30).foundationDepth(4), 8, deep);
        for (int y : new int[] {26, 27, 29}) {
            Cells dungeon = (x, at, z) -> x == 3 && at == y && z == 3 ? OpenSpace.Cell.OTHER : hall(at, 30, 50);
            assertEquals(y == 26 ? null : RejectionReason.TERRAIN, fit(camp, new Made(false, dungeon), 0).reason, "a wall at y " + y + ", the cellar starts at y 27");
        }
    }

    @Test
    void aPartAsksItsOwnColumnsAgainAndNamesWhatChanged() {
        Map<String, OpenSpace.Cell> changed = new HashMap<>();
        // The ground of one column of the first part lies 3 lower, so it gets a foundation at y 28 and 29.
        Made land = new Made(false, (x, y, z) -> {
            OpenSpace.Cell now = changed.get(x + " " + y + " " + z);
            return now != null ? now : hall(y, x == 7 && z == 14 ? 27 : 30, 50);
        });
        StructureType type = cave(30, 30);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        Placement p = planner.evaluateTest(land, ledger, type, 4, 12, Rotation.NONE).placement;
        assertNotNull(p);
        Part west = p.parts().get(0).area().minX() < p.parts().get(1).area().minX() ? p.parts().get(0) : p.parts().get(1);
        Part east = west == p.parts().get(0) ? p.parts().get(1) : p.parts().get(0);
        Object[][] cases = {{"has no floor", OpenSpace.Cell.OPEN, 9, 24, 14, 9, 30, 14}, {"no natural rock", OpenSpace.Cell.OTHER, 9, 33, 14, 9, 33, 14},
                {"no rock above", OpenSpace.Cell.OPEN, 9, 51, 14, 9, 64, 14}, {"loose ground", OpenSpace.Cell.LOOSE, 9, 45, 14, 9, 45, 14},
                {"a liquid", OpenSpace.Cell.LAVA, 9, 31, 14, 9, 31, 14}, {"a liquid", OpenSpace.Cell.LAVA, 12, 33, 14, 12, 33, 14},
                {"a liquid", OpenSpace.Cell.WATER, 9, 38, 14, 9, 38, 14}, {"a liquid", OpenSpace.Cell.LAVA, 8, 28, 14, 8, 28, 14}};
        for (Object[] c : cases) {
            changed.clear();
            for (Part part : p.parts()) {
                assertNull(PartBuilder.check(land, ledger, p, part, type, type.templates().get(0), part.area()).reason, "nothing changed");
            }
            for (int x = (int) c[2]; x <= (int) c[5]; x++) {
                for (int y = (int) c[3]; y <= (int) c[6]; y++) {
                    changed.put(x + " " + y + " " + c[4], (OpenSpace.Cell) c[1]);
                }
            }
            PartBuilder.Check check = PartBuilder.check(land, ledger, p, east, type, type.templates().get(0), east.area());
            String at = c[0] + " at " + c[2] + " " + c[3];
            assertEquals("ground changed", check.reason, at);
            assertTrue(check.detail.contains((String) c[0]), at + ": " + check.detail);
            if ((int) c[2] > 8) {
                assertNull(PartBuilder.check(land, ledger, p, west, type, type.templates().get(0), west.area()).reason, at + " is not the other part's");
            }
        }
    }

    @Test
    void noColumnOfAFloorBelowARoofMayLoseItsGround() {
        Map<Integer, OpenSpace.Cell> changed = new HashMap<>();
        Made land = new Made(true, (x, y, z) -> x == 5 && z == 5 && changed.containsKey(y) ? changed.get(y) : hall(y, 40, 60));
        StructureType type = type(StructureTypeSpec.builder().caveFloor(20, 60).maxGroundVariation(3).foundationDepth(1), 8);
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        Placement p = planner.evaluateTest(land, ledger, type, 0, 0, Rotation.NONE).placement;
        assertNotNull(p);
        Part part = p.parts().get(0);
        for (int y = 40; y > 37; y--) {
            changed.put(y, OpenSpace.Cell.OPEN);
            PartBuilder.Check check = PartBuilder.check(land, ledger, p, part, type, type.templates().get(0), part.area());
            // Within the ground variation at every height, and deeper than the foundation from the third block on.
            assertEquals(y > 38 ? "" : "a floor column has no ground within the foundation depth of 1", check.detail, "open down to " + y);
        }
    }

    @Test
    void groundBelowARoofIsAskedAgainForItsFreeSpace() {
        Map<Integer, OpenSpace.Cell> changed = new HashMap<>();
        Made land = new Made(true, (x, y, z) -> x == 5 && z == 5 && changed.containsKey(y) ? changed.get(y) : hall(y, 40, 60));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = ground(8);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        Placement p = planner.evaluateTest(land, ledger, type, 0, 0, Rotation.NONE).placement;
        assertNotNull(p);
        for (Part part : p.parts()) {
            changed.clear();
            assertNull(PartBuilder.check(land, ledger, p, part, type, type.templates().get(0), part.area()).reason);
            changed.put(44, OpenSpace.Cell.ROCK);
            assertEquals("ground changed", PartBuilder.check(land, ledger, p, part, type, type.templates().get(0), part.area()).reason);
        }
    }

    @Test
    void aCaveFloorNeverStandsInTheOpen() {
        Made meadow = new Made(false, (x, y, z) -> null);
        FoundSpot fit = fit(cave(60, 70), meadow, 4);
        assertEquals(RejectionReason.TERRAIN, fit.reason);
        assertTrue(fit.detail.contains("no rock above"), fit.detail);
        // A hole in the roof of the cave over one column is enough.
        assertEquals(RejectionReason.TERRAIN, fit(cave(30, 30), new Made(false, (x, y, z) -> x == 3 && z == 3 && y > 30 ? OpenSpace.Cell.OPEN : hall(y, 30, 50)), 0).reason);
        assertNull(fit(cave(30, 30), new Made(false, (x, y, z) -> hall(y, 30, 50)), 0).reason);
    }

    @Test
    void waterRefusesACaveFloorAndNotGroundThatAllowsIt() {
        Cells wet = (x, y, z) -> x == 2 && z == 2 && y == 31 ? OpenSpace.Cell.WATER : hall(y, 30, 50);
        assertEquals(RejectionReason.LIQUID, fit(cave(30, 30), new Made(false, wet), 0).reason);
        assertEquals(RejectionReason.LIQUID, fit(ground(8), new Made(true, wet), 0).reason);
        StructureType wetCamp = type(StructureTypeSpec.builder().caveFloor(30, 30).maxGroundVariation(3).foundationDepth(4).allowWater(true), 8);
        assertEquals(RejectionReason.LIQUID, fit(wetCamp, new Made(false, wet), 0).reason, "a cave floor never allows water");
        StructureType wading = type(StructureTypeSpec.builder().allowWater(true), 8);
        assertNull(fit(wading, new Made(true, wet), 0).reason);
        Cells above = (x, y, z) -> x == 2 && z == 2 && y == 38 ? OpenSpace.Cell.WATER : hall(y, 30, 50);
        assertEquals(RejectionReason.LIQUID, fit(cave(30, 30), new Made(false, above), 0).reason, "above a camp it would run down");
    }

    @Test
    void naturalGroundIsToldFromWhatIsBuilt() {
        for (net.minecraft.block.Block b : new net.minecraft.block.Block[] {Blocks.NETHERRACK, Blocks.SOUL_SAND, Blocks.STONE, Blocks.DIRT, Blocks.CLAY, Blocks.END_STONE,
                Blocks.QUARTZ_ORE, Blocks.MAGMA}) {
            assertEquals(OpenSpace.Cell.ROCK, BlockKinds.cell(b.getDefaultState()), b.toString());
        }
        assertEquals(OpenSpace.Cell.LOOSE, BlockKinds.cell(Blocks.GRAVEL.getDefaultState()));
        for (net.minecraft.block.Block b : new net.minecraft.block.Block[] {Blocks.BEDROCK, Blocks.GLOWSTONE, Blocks.PLANKS, Blocks.COBBLESTONE, Blocks.NETHER_BRICK,
                Blocks.STONEBRICK, Blocks.MOB_SPAWNER, Blocks.IRON_BLOCK, Blocks.STONE_STAIRS, Blocks.COBBLESTONE_WALL, Blocks.STONE_SLAB, Blocks.NETHER_BRICK_FENCE,
                Blocks.QUARTZ_BLOCK, Blocks.CONCRETE, Blocks.PURPUR_BLOCK, Blocks.PRISMARINE, Blocks.HAY_BLOCK}) {
            assertEquals(OpenSpace.Cell.OTHER, BlockKinds.cell(b.getDefaultState()), b.toString());
        }
        assertEquals(OpenSpace.Cell.OPEN, BlockKinds.cell(Blocks.FIRE.getDefaultState()));
        assertEquals(OpenSpace.Cell.LAVA, BlockKinds.cell(Blocks.FLOWING_LAVA.getDefaultState()));
        // A summary keeps the difference.
        ChunkSummary s = ChunkSummary.of(0, 0, new ChunkSummary.Reader() {
            private boolean bedrock;

            @Override
            public ChunkSummary.Kind at(int x, int y, int z) {
                bedrock = y < 5;
                return y > 60 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
            }

            @Override
            public boolean natural() {
                return !bedrock;
            }
        }, (x, z) -> 61, 62, (x, z) -> false);
        assertEquals(OpenSpace.Cell.OTHER, s.cell(3, 4, 3));
        assertEquals(OpenSpace.Cell.ROCK, s.cell(3, 5, 3));
        assertEquals(OpenSpace.Cell.OPEN, s.cell(3, 61, 3));
        assertFalse(s.cell(15, 60, 15) == OpenSpace.Cell.OTHER);
    }
}
