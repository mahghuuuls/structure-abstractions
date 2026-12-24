package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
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
import com.mahghuuuls.structureabstractions.generation.FloorModeTest.Cells;
import com.mahghuuuls.structureabstractions.generation.FloorModeTest.Made;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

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
        return nest(StructureTypeSpec.builder().ceiling(minY, maxY));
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
        assertNull(fit(nest(StructureTypeSpec.builder().ceiling(47, 50).ceilingFreeDistance(1)), (x, y, z) -> hall(y, 45, 50), 0).reason);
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
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null);
        // The nest covers x 20 to 27 and hangs by posts at x 22 and 25; a new part begins at x 24.
        Placement p = planner.evaluateTest(new Made(true, land), ledger, type, 20, 12, Rotation.NONE).placement;
        assertEquals("20 47 12", p.anchorX() + " " + p.anchorY() + " " + p.anchorZ());
        Part west = p.part(0, 0);
        Part east = p.part(1, 0);
        for (Part part : new Part[] {west, east}) {
            assertNull(PartBuilder.check(new Made(true, land), ledger, p, part, type, type.templates().get(0), part.area()).reason);
        }
        Object[][] changes = {{25, 51, 14, OpenSpace.Cell.OTHER, "no natural rock"}, {26, 48, 13, OpenSpace.Cell.OTHER, "not free"},
                {26, 47, 13, OpenSpace.Cell.WATER, "liquid"}, {28, 47, 13, OpenSpace.Cell.LAVA, "liquid"}, {26, 51, 13, OpenSpace.Cell.LOOSE, "loose ground"}, {26, 43, 13, OpenSpace.Cell.OTHER, "not free"}};
        for (Object[] c : changes) {
            Cells changed = (x, y, z) -> x == (int) c[0] && y == (int) c[1] && z == (int) c[2] ? (OpenSpace.Cell) c[3] : land.at(x, y, z);
            PartBuilder.Check there = PartBuilder.check(new Made(true, changed), ledger, p, east, type, type.templates().get(0), east.area());
            assertEquals("ground changed", there.reason, Arrays.toString(c));
            assertTrue(there.detail.contains((String) c[4]) && there.detail.contains(c[0] + " "), Arrays.toString(c) + " " + there.detail);
            assertNull(PartBuilder.check(new Made(true, changed), ledger, p, west, type, type.templates().get(0), west.area()).reason, "the other part is not touched");
        }
    }
}
