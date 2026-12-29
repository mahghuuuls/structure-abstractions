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
import java.util.List;
import java.util.function.IntBinaryOperator;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.api.TypeStatus;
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
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** What is too big for a request, and that nothing else is refused for its size. */
class RequestSizeTest {

    private static final int SURFACE = 62;
    private static final int GROUND = 5;

    private final GenerationStats stats = new GenerationStats();
    private final CandidatePlanner planner = new CandidatePlanner(stats, new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** A template with a stone floor of the given sides, one air block in the file, and clear boxes above it. */
    private static Template template(String name, int sideX, int sideZ, Box... clear) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < sideX; x++) {
            for (int z = 0; z < sideZ; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONE.getDefaultState(), null, false));
            }
        }
        blocks.add(new TemplateBlock(0, 1, 0, Blocks.AIR.getDefaultState(), null, true));
        return new Template(new ResourceLocation("test", name), 128, 100, 128, TemplateBlocks.of(blocks), new Declarations(GROUND, VolumeSet.empty(),
                Collections.emptyList(), Collections.emptyList(), VolumeSet.of(clear), VolumeSet.empty(), VolumeSet.empty()));
    }

    private static StructureType island(Template... templates) {
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().chance(1).spacing(0).island();
        for (Template t : templates) {
            spec.template(t.id());
        }
        return new StructureType(new ResourceLocation("test:isle"), spec.build(), Arrays.asList(templates), EnumSet.of(Rotation.NONE),
                Collections.<String>emptyList());
    }

    /** Open sea of one depth, everywhere. */
    private static Terrain sea(int floor) {
        return sea((x, z) -> floor);
    }

    private static Terrain sea(IntBinaryOperator floor) {
        return new SiteModeTest.Land() {
            @Override
            public int waterDepth(int x, int z) {
                return SURFACE - floor.applyAsInt(x, z);
            }

            @Override
            public int highestSurface(int x, int z) {
                return SURFACE;
            }
        };
    }

    private CandidatePlanner.Outcome request(Terrain terrain, PlacementLedger ledger, StructureType type) {
        return planner.evaluateRequest(terrain, CandidatePlannerTest.LAND, ledger, type, 0, 0, Rotation.NONE, "a");
    }

    @Test
    void theLimitCountsBlocksAndClearedCellsButNoAir() {
        Template most = template("most", 1, 1, Box.ofSize(0, 1, 0, 100, 59, 100), Box.ofSize(0, 60, 0, 99, 1, 100), Box.ofSize(0, 61, 0, 99, 1, 1));
        assertEquals(600_000, most.blocksToWrite());
        assertNull(StructureType.tooBigForRequest(most, 0));
        assertNull(island(most).tooBigForRequest());
        assertNotNull(StructureType.tooBigForRequest(most, 1));
        Template over = template("over", 1, 2, Box.ofSize(0, 1, 0, 100, 59, 100), Box.ofSize(0, 60, 0, 99, 1, 100), Box.ofSize(0, 61, 0, 99, 1, 1));
        assertEquals("template test:over writes 600,001 blocks; the most for a request is 600,000", island(most, over).tooBigForRequest());
        assertEquals("template test:most writes 600,250 blocks here, 250 of them below or above it; the most for a request is 600,000",
                StructureType.tooBigForRequest(most, 250));
    }

    @Test
    void theStatusOfATypeSaysWhatIsTooBig() {
        TypeStatus status = TypeStatus.registered(Collections.<String>emptyList(), null, "why");
        assertEquals(TypeStatus.State.ENABLED, status.state());
        assertEquals("why", status.tooBigForRequest());
        assertNull(TypeStatus.notRegistered().tooBigForRequest());
    }

    @Test
    void aTemplateThatIsAlwaysTooBigIsRefusedBeforeItsLandIsReadAndLeavesTheKeyFree() {
        Template huge = template("huge", 1, 1, Box.ofSize(0, 1, 0, 128, 40, 128));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Terrain unread = new SiteModeTest.Land() {
            @Override
            public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
                throw new AssertionError("the land was read");
            }
        };
        CandidatePlanner.Outcome o = request(unread, ledger, island(huge));
        assertEquals(RejectionReason.TOO_BIG, o.reason);
        assertTrue(o.detail.contains("test:huge writes 655,361 blocks;"), o.detail);
        assertTrue(ledger.all().isEmpty());
        assertEquals(1L, stats.rejections(RejectionReason.TOO_BIG));
        assertNotNull(request(sea(40), ledger, island(template("small", 128, 128))).placement, "the same key builds another type");
    }

    @Test
    void theFillBelowAnIslandCountsAtItsSpot() {
        // 16,384 blocks and 475,136 cleared cells: six more layers of 16,384 fit, seven do not.
        StructureType type = island(template("isle", 128, 128, Box.ofSize(0, 1, 0, 128, 29, 128)));
        assertNull(type.tooBigForRequest());
        int lowest = SURFACE - GROUND;
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome deep = request(sea(lowest - 8), ledger, type);
        assertEquals(RejectionReason.TOO_BIG, deep.reason);
        assertTrue(deep.detail.contains("606,208 blocks here, 114,688 of them below or above it"), deep.detail);
        assertTrue(ledger.all().isEmpty());
        assertNotNull(request(sea(lowest - 7), ledger, type).placement);
    }

    @Test
    void onlyTheFilledCellsCountOnAnUnevenFloor() {
        // Two holes of 30 blocks far apart in each part: few filled cells, in wide boxes.
        StructureType type = island(template("isle", 128, 128, Box.ofSize(0, 1, 0, 128, 29, 128)));
        int lowest = SURFACE - GROUND;
        CandidatePlanner.Outcome o = request(sea((x, z) -> (x & 15) == (z & 15) && ((x & 15) == 9 || (x & 15) == 6) ? lowest - 31 : lowest - 1),
                LedgerTestAccess.ledgerForRequests(0), type);
        assertNotNull(o.placement, o.reason + " " + o.detail);
        assertTrue(o.placement.terrainChangeSpace().size() > 600_000, "with the boxes it would be above the limit");
    }

    @Test
    void onlyWhatIsBuiltInOneStepIsRefusedForItsSize() {
        StructureType type = island(template("huge", 1, 1, Box.ofSize(0, 1, 0, 128, 40, 128)));
        assertEquals(RejectionReason.TOO_BIG,
                planner.evaluateTest(sea(40), LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE).reason);
        CandidatePlanner.Outcome any = planner.evaluateTest(sea(40), LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE,
                Purpose.test(true, null));
        assertNotNull(any.placement, any.reason + " " + any.detail);
        assertTrue(any.placement.test());
        assertFalse(Purpose.GENERATION.limited);
        assertFalse(Purpose.GENERATION.test);
    }
}
