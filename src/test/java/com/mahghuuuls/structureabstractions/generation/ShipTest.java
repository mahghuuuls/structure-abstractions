package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.IslandTest.Sea;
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

/** Ships: the water line, the water below the hull and the hold. */
class ShipTest {

    private static final ResourceLocation SHIP = new ResourceLocation("test:ship");
    private static final int SURFACE = 62;
    private static final int SIDE = 40;
    /** Three layers below the water line and one level with it. */
    private static final int LINE = 3;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** A hull of 40 by 30, four layers deep, with a cleared hold inside and nothing in one corner column. */
    private static Template ship() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < 30; z++) {
                boolean wall = x <= 1 || z <= 1 || x == SIDE - 1 || z == 29;
                for (int y = 0; y <= LINE + 1; y++) {
                    if ((wall || y == 0 || y == LINE + 1) && !(x == 0 && z == 0)) {
                        blocks.add(new TemplateBlock(x, y, z, Blocks.PLANKS.getDefaultState(), null, false));
                    }
                }
            }
        }
        Declarations declared = new Declarations(LINE, VolumeSet.empty(), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.of(Box.between(2, 1, 2, SIDE - 2, LINE, 28)), VolumeSet.empty(), VolumeSet.empty());
        return new Template(SHIP, SIDE, 8, 30, TemplateBlocks.of(blocks), declared);
    }

    private static StructureTypeSpec.Builder spec() {
        return StructureTypeSpec.builder().chance(1).spacing(0).ship();
    }

    private static StructureType type(StructureTypeSpec.Builder spec, Rotation rotation) {
        return new StructureType(SHIP, spec.template(SHIP).build(), Collections.singletonList(ship()), EnumSet.of(rotation), Collections.<String>emptyList());
    }

    private static FoundSpot fit(Sea sea, StructureType type) {
        return SiteMode.of(type, SiteModeTest.OPEN).fit(sea, SiteModeTest.spot(type, true));
    }

    private static Sea sea(int depthAt30And2) {
        Sea sea = new Sea();
        sea.floor = (x, z) -> x == 30 && z == 2 ? SURFACE - depthAt30And2 : 40;
        return sea;
    }

    private static final CandidatePlanner PLANNER = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    private static Placement placed(Sea sea, PlacementLedger ledger, StructureType type, Rotation rotation) {
        CandidatePlanner.Outcome o = PLANNER.evaluateTest(sea, ledger, type, -7, 13, rotation);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        return o.placement;
    }

    @Test
    void theWaterLineIsTheSurfaceAndWaterGoesOnBelowTheHull() {
        StructureType type = type(spec(), Rotation.NONE);
        assertSame(ShipMode.INSTANCE, SiteMode.of(type, SiteModeTest.OPEN));
        FoundSpot open = fit(new Sea(), type);
        assertNull(open.reason, open.detail);
        assertEquals(SURFACE - LINE, open.anchorY);
        assertNull(fit(sea(LINE + 2), type).reason, "four layers in the water and one block below them");
        FoundSpot touches = fit(sea(LINE + 1), type);
        assertEquals(RejectionReason.TERRAIN, touches.reason);
        assertTrue(touches.detail.contains("30 2 is 4 deep"), touches.detail);
        assertEquals(RejectionReason.TERRAIN, fit(sea(0), type).reason, "land");
        // The corner without a block belongs to the footprint too.
        Sea corner = new Sea();
        corner.floor = (x, z) -> x == 0 && z == 0 ? SURFACE - LINE - 1 : 40;
        assertEquals(RejectionReason.TERRAIN, fit(corner, type).reason);
    }

    @Test
    void theAuthorCanAskForDeeperWaterButNotForLess() {
        StructureType deep = type(spec().waterDepth(9, 9), Rotation.NONE);
        assertNull(fit(sea(9), deep).reason, "the highest depth does not count: the rest of the sea is 22 deep");
        assertEquals(RejectionReason.TERRAIN, fit(sea(8), deep).reason);
        StructureType less = type(spec().waterDepth(1, 60), Rotation.NONE);
        assertNull(fit(sea(LINE + 2), less).reason);
        assertEquals(RejectionReason.TERRAIN, fit(sea(LINE + 1), less).reason);
    }

    @Test
    void nothingIsWrittenBelowTheHullInAnyRotation() {
        for (Rotation rotation : Rotation.values()) {
            Placement p = placed(new Sea(), LedgerTestAccess.ledgerForRequests(0), type(spec(), rotation), rotation);
            assertEquals(StructureTypeSpec.PlacementMode.SHIP, p.mode());
            assertEquals(SURFACE - LINE, p.anchorY());
            assertTrue(p.foundation().isEmpty() && p.work().isEmpty() && p.island() == null);
            assertEquals(p.anchorY(), p.structureSpace().union(p.terrainChangeSpace()).bounds().minY());
            assertEquals((SIDE - 3) * 27 * LINE, p.terrainChangeSpace().size(), "only the hold is cleared");
            assertTrue(p.parts().size() > 1, "built in parts");
        }
    }

    @Test
    void aPartIsWrittenOnlyWhileItsWaterIsDeepEnough() {
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        StructureType type = type(spec().waterDepth(9, 255), Rotation.NONE);
        Placement p = placed(new Sea(), ledger, type, Rotation.NONE);
        assertEquals(9, p.planWaterDepth());
        StructureType changed = type(spec(), Rotation.NONE);
        Part part = p.parts().get(0);
        int x = Math.max(p.anchorX(), part.area().minX()) + 1;
        int z = Math.max(p.anchorZ(), part.area().minZ()) + 1;
        Sea now = new Sea();
        for (int depth : new int[] {22, 9, 8, 0}) {
            now.floor = (a, b) -> a == x && b == z ? SURFACE - depth : 40;
            PartBuilder.Check check = PartBuilder.check(now, ledger, p, part, changed, ship(), part.area());
            assertEquals(depth >= 9 ? null : "ground changed", check.reason, depth + " deep " + check.detail);
        }
        now.floor = (a, b) -> a == x + 40 && b == z ? SURFACE : 40;
        assertNull(PartBuilder.check(now, ledger, p, part, changed, ship(), part.area()).reason, "outside the part");
    }
}
