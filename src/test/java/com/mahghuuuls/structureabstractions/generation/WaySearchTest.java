package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.AirSettings;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** Ways from the doors of an underground structure to a cave or to the surface, on land made for the test. */
class WaySearchTest {

    private static final ResourceLocation CRYPT = new ResourceLocation("test:crypt");
    /** A door in the middle of the north side, z 0, and one in the south side, z 6; 1 wide and 2 high, floor at y 1. */
    private static final String DOORS = "{\"format\": 2, \"doors\": [{\"name\": \"north\", \"kind\": \"way_in\", \"cells\": [[3,1,0],[3,2,0]]}, "
            + "{\"name\": \"south\", \"kind\": \"way_in\", \"cells\": [[3,1,6],[3,2,6]]}, "
            + "{\"name\": \"inner\", \"cells\": [[0,1,3],[0,2,3]]}]}";

    private final CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), null, null, null, null, null, null, null, new ServerRunRules(null, null, null));

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Stone up to y 64 with other blocks put into it. */
    static final class Rock extends CandidatePlannerTest.FakeTerrain {
        final Map<BlockPos, IBlockState> put = new HashMap<>();
        /** Chunks whose blocks cannot be made known. */
        final Set<Long> unread = new HashSet<>();

        @Nullable
        @Override
        public String readable(int chunkX, int chunkZ) {
            return unread.contains(key(chunkX, chunkZ)) ? "no preview" : super.readable(chunkX, chunkZ);
        }

        Rock fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
            for (BlockPos p : BlockPos.getAllInBox(new BlockPos(x1, y1, z1), new BlockPos(x2, y2, z2))) {
                put.put(p, block.getDefaultState());
            }
            return this;
        }

        @Override
        public IBlockState block(int x, int y, int z) {
            IBlockState there = put.get(new BlockPos(x, y, z));
            return there != null ? there : y > 64 || y < 0 ? Blocks.AIR.getDefaultState() : Blocks.STONE.getDefaultState();
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return block(x, y, z).getBlock() == Blocks.AIR;
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return BlockKinds.underground(block(x, y, z));
        }

        @Override
        public OpenSpace.Cell cell(int x, int y, int z) {
            return BlockKinds.cell(block(x, y, z));
        }
    }

    private static StructureTypeSpec.Builder spec() {
        // The crypt is 5 high, so its floor lies at y 20 and that of its doors at y 21.
        return StructureTypeSpec.builder().template(CRYPT).chance(1).underground(20, 24);
    }

    private static StructureType type(StructureTypeSpec.Builder spec) {
        DefinitionRegistry registry = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
            }

            @Override
            public void error(String message) {
            }
        });
        registry.register(CRYPT, spec.build());
        BlockFiles files = new BlockFiles().put("test:crypt", 7, 5, 7, DOORS);
        registry.closeAndLoad(files, files, new PackTemplates(new File("no-such-folder")));
        assertTrue(registry.get(CRYPT).enabled(), registry.get(CRYPT).disabledReasons().toString());
        return registry.get(CRYPT);
    }

    private static PlacementLedger ledger() {
        return LedgerTestAccess.ledgerForRequests(0);
    }

    /** The crypt at x 100 to 106 and z 100 to 106, unturned: its north way runs along x 102 to 104 from z 99 down. */
    private CandidatePlanner.Outcome place(Rock land, StructureType type, PlacementLedger ledger) {
        return planner.evaluateTest(land, ledger, type, 100, 100, Rotation.NONE);
    }

    /** A cave of this floor height across the north lane, from z {@code near} away. */
    private static Rock cave(int floor, int near) {
        return new Rock().fill(95, floor, near - 9, 112, floor + 5, near, Blocks.AIR);
    }

    private static List<Integer> floors(Placement p) {
        List<Integer> floors = new ArrayList<>();
        for (Box step : p.work().dug()) {
            floors.add(step.minY());
        }
        return floors;
    }

    @Test
    void aLevelWayRunsFromTheDoorToTheCaveAndOpensThatDoorOnly() {
        CandidatePlanner.Outcome o = place(cave(21, 93), type(spec().cavePath()), ledger());
        assertNotNull(o.placement, o.reason + " " + o.detail);
        assertEquals("[21, 21, 21, 21, 21, 21]", floors(o.placement).toString());
        assertEquals(Box.between(102, 21, 99, 104, 23, 99), o.placement.work().dug().get(0));
        assertEquals(Box.between(102, 21, 94, 104, 23, 94), o.placement.work().dug().get(5));
        assertEquals("cave path from door north to the north", o.placement.way().toString());
        assertEquals("[test:crypt open north]", o.placement.assembly().toString());
        assertEquals(o.template.identity(), o.placement.templateIdentity());
        assertTrue(o.placement.terrainChangeSpace().contains(101, 19, 94) && o.placement.terrainChangeSpace().contains(105, 25, 93));
        assertFalse(o.placement.terrainChangeSpace().contains(103, 21, 92), "nothing is kept further into the cave");
    }

    @Test
    void theShortestWayWinsThenTheDoorThatIsDeclaredFirst() {
        StructureType type = type(spec().cavePath());
        assertEquals("south", place(cave(21, 90).fill(95, 21, 111, 112, 26, 120, Blocks.AIR), type, ledger()).placement.way().door());
        assertEquals("north", place(cave(21, 93).fill(95, 21, 113, 112, 26, 122, Blocks.AIR), type, ledger()).placement.way().door(), "both 6 long");
    }

    @Test
    void theWayClimbsAndFallsOneBlockForEachStep() {
        StructureType type = type(spec().cavePath());
        Placement up = place(cave(25, 93), type, ledger()).placement;
        List<Integer> floors = floors(up);
        assertEquals(21, (int) floors.get(0), "level at the door");
        // The last floor may lie one above the floor of the cave, or level with it.
        assertTrue(floors.get(5) == 25 || floors.get(5) == 26, floors.toString());
        for (int i = 0; i < floors.size(); i++) {
            boolean higherBeside = i > 0 && floors.get(i - 1) > floors.get(i) || i + 1 < floors.size() && floors.get(i + 1) > floors.get(i);
            assertEquals(higherBeside ? 4 : 3, up.work().dug().get(i).sizeY(), "room to jump at step " + i + " of " + floors);
        }
        List<Integer> down = floors(place(cave(17, 93), type, ledger()).placement);
        assertTrue(down.get(5) == 17 || down.get(5) == 18, down.toString());
        assertNull(place(cave(30, 93), type(spec().cavePath(6)), ledger()).placement, "too steep for six steps");
    }

    @Test
    void theLongestWayIsTheOneTheAuthorAllows() {
        StructureType type = type(spec().cavePath(10));
        assertEquals(10, place(cave(21, 89), type, ledger()).placement.work().dug().size());
        CandidatePlanner.Outcome far = place(cave(21, 88), type, ledger());
        assertEquals(RejectionReason.NO_WAY_IN, far.reason);
        assertTrue(far.detail.contains("holds at 1 height"), far.detail);
        assertNotNull(place(cave(21, 88), type(spec()), ledger()).placement, "a type that asks for no way is not refused");
        assertNull(place(cave(21, 88), type(spec()), ledger()).placement.way());
    }

    @Test
    void theNextHeightIsTriedWhenOneHasNoWay() {
        // Lava across both lanes at the lowest heights only.
        Rock land = new Rock().fill(95, 24, 80, 112, 40, 90, Blocks.AIR).fill(100, 16, 96, 106, 24, 96, Blocks.LAVA).fill(100, 16, 110, 106, 60, 110, Blocks.LAVA);
        StructureType type = type(StructureTypeSpec.builder().template(CRYPT).chance(1).underground(20, 40).cavePath());
        Placement p = place(land, type, ledger()).placement;
        assertNotNull(p);
        assertTrue(p.work().dug().get(3).minY() > 25, "above the lava with a block between: " + floors(p));
    }

    @Test
    void aSmallHoleIsNoCaveAndNoWayRunsIntoTheOpen() {
        StructureType type = type(spec().cavePath());
        Rock hole = new Rock().fill(101, 21, 91, 105, 24, 93, Blocks.AIR);
        assertEquals(RejectionReason.NO_WAY_IN, place(hole, type, ledger()).reason, "60 blocks of air");
        hole.fill(101, 25, 93, 104, 25, 93, Blocks.AIR);
        assertNotNull(place(hole, type, ledger()).placement, "64 blocks of air");
        Rock valley = new Rock().fill(60, 21, 60, 140, 64, 93, Blocks.AIR);
        assertEquals(RejectionReason.NO_WAY_IN, place(valley, type, ledger()).reason, "no rock above the end: that is the surface");
        Rock slit = cave(21, 93).fill(80, 21, 96, 130, 64, 96, Blocks.AIR);
        assertEquals(RejectionReason.NO_WAY_IN, place(slit, type, ledger()).reason, "a way does not cross land that is open to the sky");
    }

    /** Land open to the sky from this floor height up, from z {@code near} away. */
    private static Rock valley(int floor, int near) {
        return new Rock().fill(60, floor, 60, 140, 64, near, Blocks.AIR);
    }

    private static final String NORTH = "surface path from door north to the north";

    @Test
    void aSurfacePathComesOutInTheOpenAirOnNaturalGround() {
        StructureType type = type(spec().surfacePath());
        Placement p = place(valley(21, 93), type, ledger()).placement;
        assertEquals(NORTH, p.way().toString());
        assertEquals("[21, 21, 21, 21, 21, 21]", floors(p).toString());
        // Without a valley it climbs, one block for each step, from y 21 to the top of the land at y 64.
        List<Integer> up = floors(place(new Rock(), type, ledger()).placement);
        assertTrue(up.size() == 45 && up.get(44) == 65, up.toString());
        assertEquals(RejectionReason.NO_WAY_IN, place(new Rock(), type(spec().surfacePath(44)), ledger()).reason, "too deep for this length");
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 93), type(spec().surfacePath(20)), ledger()).reason, "a cave is no surface");
        // On a floor that somebody built, or below trees and plants.
        assertEquals(RejectionReason.NO_WAY_IN, place(valley(21, 93).fill(60, 15, 60, 140, 20, 93, Blocks.PLANKS), type(spec().surfacePath(20)), ledger()).reason);
        assertNotNull(place(valley(21, 93).fill(60, 30, 60, 140, 33, 93, Blocks.LEAVES), type, ledger()).placement, "leaves are open air");
        assertEquals(6, place(valley(21, 93).fill(60, 21, 60, 140, 21, 93, Blocks.SNOW_LAYER), type, ledger()).placement.work().dug().size(), "through snow");
        assertTrue(place(valley(21, 93).fill(60, 21, 93, 140, 25, 93, Blocks.LOG), type, ledger()).placement.work().dug().size() > 6, "not into a tree");
    }

    @Test
    void aSurfacePathDoesNotEndUnderOrBesideWater() {
        StructureType type = type(spec().surfacePath(8));
        assertNotNull(place(valley(21, 93), type, ledger()).placement);
        assertEquals(RejectionReason.NO_WAY_IN, place(valley(21, 93).fill(60, 21, 60, 140, 30, 93, Blocks.WATER), type, ledger()).reason, "under water");
        assertEquals(RejectionReason.NO_WAY_IN, place(valley(21, 93).fill(60, 21, 60, 140, 30, 88, Blocks.WATER), type, ledger()).reason, "a lake beside the mouth");
        assertNotNull(place(valley(21, 93).fill(60, 20, 60, 140, 20, 91, Blocks.WATER), type, ledger()).placement, "a river below");
    }

    @Test
    void theShorterKindWinsAndTheCaveWhenBothAreEquallyLong() {
        StructureType both = type(spec().cavePath().surfacePath());
        // The surface to the north, a cave to the south, whose lane starts at z 107.
        for (int[] c : new int[][] {{93, 113, 6}, {93, 112, 5}, {93, 114, 6}, {92, 113, 6}}) {
            Placement p = place(valley(21, c[0]).fill(95, 21, c[1], 112, 26, c[1] + 9, Blocks.AIR), both, ledger()).placement;
            boolean surface = 99 - c[0] < c[1] - 107;
            assertEquals(surface ? NORTH : "cave path from door south to the south", p.way().toString(), c[0] + " " + c[1]);
            assertEquals(c[2], p.work().dug().size());
        }
        // Both behind the same door, a cave whose floor is higher.
        Rock one = new Rock().fill(95, 21, 60, 112, 23, 93, Blocks.AIR).fill(80, 21, 60, 130, 70, 92, Blocks.AIR);
        assertEquals("cave path from door north to the north", place(one, both, ledger()).placement.way().toString(), "under an edge of rock");
        assertEquals(NORTH, place(one, type(spec().surfacePath()), ledger()).placement.way().toString());
        // A cave below the open land, both six steps away: level to the surface, down to the cave.
        Rock above = valley(21, 93).fill(95, 16, 60, 112, 18, 93, Blocks.AIR);
        Placement down = place(above, both, ledger()).placement;
        assertEquals("cave path from door north to the north", down.way().toString());
        assertEquals(6, down.work().dug().size());
        Placement level = place(above, type(spec().surfacePath()), ledger()).placement;
        assertEquals(NORTH, level.way().toString());
        assertEquals(6, level.work().dug().size());
        // The surface on both sides, equally far.
        assertEquals(NORTH, place(valley(21, 93).fill(60, 21, 113, 140, 64, 150, Blocks.AIR), both, ledger()).placement.way().toString());
        assertEquals("surface path from door south to the south", place(valley(21, 93).fill(60, 21, 112, 140, 64, 150, Blocks.AIR), both, ledger()).placement.way().toString());
        assertEquals(8, place(cave(21, 91), type(spec().cavePath(8).surfacePath(4)), ledger()).placement.work().dug().size());
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 90), type(spec().cavePath(8).surfacePath(20)), ledger()).reason, "each kind has its own length");
        assertEquals(RejectionReason.NO_WAY_IN, place(valley(21, 90), type(spec().cavePath(20).surfacePath(8)), ledger()).reason);
    }

    @Test
    void thereIsNoSurfaceBelowARoof() {
        Rock land = valley(21, 93);
        land.roofed = true;
        assertEquals(RejectionReason.NO_WAY_IN, place(land, type(spec().surfacePath()), ledger()).reason);
    }

    @Test
    void aRequestAsksForSeenLandWhereItsWayRunsOnly() {
        StructureType type = type(spec().surfacePath());
        // The crypt with its shell covers chunk 6 6 only; the way north runs through chunks 6 5 to z 94.
        for (int[] c : new int[][] {{6, 6, 1}, {6, 5, 1}, {6, 4, 0}, {6, 7, 0}, {5, 5, 0}, {6, 9, 0}}) {
            RequestedLand seen = CandidatePlannerTest.land(Collections.singleton(CandidatePlannerTest.FakeTerrain.key(c[0], c[1])), null);
            CandidatePlanner.Outcome o = planner.evaluateRequest(valley(21, 93), seen, ledger(), type, 100, 100, Rotation.NONE, "a");
            assertEquals(c[2] == 1 ? RejectionReason.VISITED : null, o.reason, "chunk " + c[0] + " " + c[1] + " " + o.detail);
        }
    }

    @Test
    void aRequestMayStandBesideSeenLandThatOnlyItsShellTouches() {
        StructureType type = type(spec());
        // The crypt covers x 96 to 102; its shell reaches x 95, in chunk 5.
        for (int[] c : new int[][] {{5, 6, 0}, {6, 6, 1}, {7, 6, 0}}) {
            RequestedLand seen = CandidatePlannerTest.land(Collections.singleton(CandidatePlannerTest.FakeTerrain.key(c[0], c[1])), null);
            CandidatePlanner.Outcome o = planner.evaluateRequest(new Rock(), seen, ledger(), type, 96, 100, Rotation.NONE, "a");
            assertEquals(c[2] == 1 ? RejectionReason.VISITED : null, o.reason, "chunk " + c[0] + " " + c[1] + " " + o.detail);
        }
    }

    @Test
    void aStructureThatStandsDoesNotBlockItsOwnWay() {
        PlacementLedger ledger = ledger();
        assertNotNull(place(cave(21, 93), type(spec().cavePath()), ledger).placement);
        Box around = Box.between(90, 0, 80, 120, 255, 120);
        assertTrue(ledger.takenNear(around, CRYPT, 100, 100).isEmpty());
        assertFalse(ledger.takenNear(around, CRYPT, 100, 101).isEmpty());
        assertFalse(ledger.takenNear(around, new ResourceLocation("test:other"), 100, 100).isEmpty());
    }

    @Test
    void aWayKeepsOutOfTheFreeSpaceBelowAHangingStructure() {
        PlacementLedger ledger = ledger();
        StructureType type = type(spec().cavePath().spacing(0));
        ResourceLocation nest = new ResourceLocation("test:nest");
        // It hangs 6 blocks above the way.
        assertNotNull(ledger.reserve(new Candidate(nest, nest, 0, 102, 30, 95, Rotation.NONE, VolumeSet.of(Box.ofSize(102, 30, 95, 3, 5, 2)), VolumeSet.empty(),
                Collections.<Box>emptyList(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED)
                .ceiling(new AirSettings(6, 120, 9))).placement());
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 93), type, ledger).reason);
        assertNotNull(place(cave(21, 93), type, ledger()).placement);
    }

    /** What is dug counts too: a player saw the chunk that only the way reaches. */
    @Test
    void aRequestIsRefusedWhenAPlayerSawTheLandOfItsWay() {
        StructureType type = type(spec().cavePath());
        Placement p = planner.evaluateRequest(cave(21, 93), CandidatePlannerTest.land(Collections.<Long>emptySet(), null), ledger(), type, 100, 100, Rotation.NONE, "a").placement;
        assertTrue(p.work().bounds().minZ() < 96);
        RequestedLand seen = CandidatePlannerTest.land(Collections.singleton(CandidatePlannerTest.FakeTerrain.key(6, 5)), null);
        assertEquals(RejectionReason.VISITED, planner.evaluateRequest(cave(21, 93), seen, ledger(), type, 100, 100, Rotation.NONE, "a").reason);
    }

    @Test
    void theCaveLiesInFrontOfTheEndAndIsDryThere() {
        StructureType type = type(spec().cavePath(6));
        // Wide open beside the way, where a lining would close it, but with 18 blocks of air in front of the end only.
        Rock beside = new Rock().fill(95, 21, 94, 101, 26, 98, Blocks.AIR).fill(95, 21, 93, 103, 22, 93, Blocks.AIR);
        assertEquals(RejectionReason.NO_WAY_IN, place(beside, type, ledger()).reason, "beside the way");
        assertNotNull(place(beside.fill(95, 21, 88, 103, 22, 92, Blocks.AIR), type, ledger()).placement, "in front of it");
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 93).fill(103, 23, 84, 103, 23, 84, Blocks.WATER), type, ledger()).reason, "9 blocks from the end, beside air 8 away");
        assertNotNull(place(cave(21, 93).fill(103, 23, 83, 103, 23, 83, Blocks.WATER), type, ledger()).placement, "10 blocks away");
        assertNotNull(place(cave(21, 93).fill(103, 20, 90, 103, 20, 90, Blocks.LAVA), type, ledger()).placement, "lower than the floor");
        assertNotNull(place(cave(21, 93).fill(103, 27, 90, 103, 29, 90, Blocks.SAND), type, ledger()).placement, "sand with rock on it");
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 93).fill(103, 27, 90, 103, 29, 90, Blocks.SAND).fill(103, 30, 90, 103, 30, 90, Blocks.WATER), type, ledger()).reason,
                "sand with a river on it");
    }

    @Test
    void theWayKeepsAwayFromLiquidsBuiltBlocksAndBedrock() {
        StructureType type = type(spec().cavePath());
        for (int[] at : new int[][] {{103, 22, 96}, {101, 21, 96}, {105, 24, 95}, {103, 20, 97}, {101, 24, 93}}) {
            for (Block liquid : new Block[] {Blocks.LAVA, Blocks.WATER}) {
                // Bedrock above and below leaves room for the level way only.
                Rock level = cave(21, 93).fill(100, 10, 94, 106, 20, 98, Blocks.BEDROCK).fill(100, 24, 94, 106, 40, 98, Blocks.BEDROCK);
                assertNotNull(place(level, type, ledger()).placement);
                Rock land = level.fill(at[0], at[1], at[2], at[0], at[1], at[2], liquid);
                assertEquals(RejectionReason.NO_WAY_IN, place(land, type, ledger()).reason, liquid + " at " + at[0] + " " + at[1] + " " + at[2]);
            }
        }
        assertEquals(6, place(cave(21, 93).fill(100, 22, 96, 100, 22, 96, Blocks.LAVA), type, ledger()).placement.work().dug().size(), "two blocks away");
        assertEquals(1, place(cave(21, 98), type, ledger()).placement.work().dug().size());
        SiteMode.Spot spot = new SiteMode.Spot(UndergroundMode.INSTANCE, type, type.templates().get(0), Rotation.NONE, 100, 100, 0, false);
        assertNotNull(new WaySearch(cave(21, 98), spot, area -> Collections.emptyList(), 20, 20).at(20));
        assertNull(new WaySearch(cave(21, 98).fill(101, 20, 99, 101, 20, 99, Blocks.WATER), spot, area -> Collections.emptyList(), 20, 20).at(20), "beside a way of one step");
        assertNull(new WaySearch(cave(21, 98).fill(101, 20, 98, 101, 20, 98, Blocks.WATER), spot, area -> Collections.emptyList(), 20, 20).at(20), "in front of it");
        assertNotNull(new WaySearch(cave(20, 97), spot, area -> Collections.emptyList(), 20, 20).at(20));
        assertNull(new WaySearch(cave(20, 97).fill(103, 23, 98, 103, 23, 98, Blocks.BEDROCK), spot, area -> Collections.emptyList(), 20, 20).at(20), "no room to jump");
        for (Block built : new Block[] {Blocks.PLANKS, Blocks.COBBLESTONE, Blocks.BEDROCK, Blocks.OBSIDIAN}) {
            assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 93).fill(95, 5, 96, 112, 60, 96, built), type, ledger()).reason, built.toString());
        }
    }

    @Test
    void theWayKeepsAwayFromWhatOthersHold() {
        StructureType type = type(spec().cavePath().spacing(0));
        StructureType closed = type(spec().spacing(0));
        PlacementLedger ledger = ledger();
        // Another crypt without a way, beside the lane: x 106 to 112, z 88 to 94, with its shell from x 105.
        assertNotNull(planner.evaluateTest(new Rock(), ledger, closed, 106, 88, Rotation.NONE).placement);
        assertEquals(RejectionReason.NO_WAY_IN, place(cave(21, 86), type, ledger).reason);
        PlacementLedger beside = ledger();
        assertNotNull(planner.evaluateTest(new Rock(), beside, closed, 107, 88, Rotation.NONE).placement);
        assertNotNull(place(cave(21, 86).fill(107, 0, 80, 112, 60, 87, Blocks.STONE), type, beside).placement, "one column further");
        // The way is there first: a crypt that would keep its rock where the way runs is refused.
        PlacementLedger first = ledger();
        assertNotNull(place(cave(21, 86), type, first).placement);
        assertEquals(RejectionReason.RESERVED, planner.evaluateTest(new Rock(), first, closed, 106, 88, Rotation.NONE).reason);
    }

    @Test
    void everyLaneIsNewLandThatIsThere() {
        StructureType type = type(spec().cavePath());
        for (Rotation r : Rotation.values()) {
            for (Template t : type.templates()) {
                Box extent = t.view(r).extent();
                Box all = UndergroundMode.INSTANCE.columns(type.spec(), t.view(r), 0, 0);
                int reach = UndergroundMode.INSTANCE.reach(type.spec());
                assertTrue(all.minX() >= extent.minX() - reach && all.maxX() <= extent.maxX() + reach && all.minZ() >= extent.minZ() - reach
                        && all.maxZ() <= extent.maxZ() + reach, "a candidate is looked for as far as it reads: " + r);
                assertEquals(33, Math.max(extent.minX() - all.minX(), extent.minZ() - all.minZ()), r + " " + all);
            }
        }
        Rock old = cave(21, 93);
        old.oldChunks.add(CandidatePlannerTest.FakeTerrain.key(6, 8));
        assertEquals(RejectionReason.OLD_TERRAIN, place(old, type, ledger()).reason, "the south lane ends in chunk 6 8");
        Rock missing = cave(21, 93);
        missing.notReady.add(CandidatePlannerTest.FakeTerrain.key(6, 8));
        assertNotNull(place(missing, type, ledger()).notAttempted);
        Rock unread = cave(21, 93);
        unread.unread.add(CandidatePlannerTest.FakeTerrain.key(6, 8));
        CandidatePlanner.Outcome refused = place(unread, type, ledger());
        assertEquals(RejectionReason.TERRAIN, refused.reason, "the way to the north would do, but another day the south could be known");
        assertTrue(refused.detail.contains("chunk 6 8: no preview"), refused.detail);
    }

    @Test
    void aPartDigsSetsAndRefusesByTheLandThatIsThere() {
        StructureType type = type(spec().cavePath());
        PlacementLedger first = ledger();
        Placement made = place(cave(21, 86), type, first).placement;
        for (PlacementLedger run : new PlacementLedger[] {first, LedgerTestAccess.reloaded(first)}) {
            Placement p = run.get(made.id());
            assertEquals(made.way().toString(), p.way().toString());
            assertEquals(made.work().dug(), p.work().dug());
            Template template = type.opened(type.templates().get(0), Collections.singletonList("north"));
            // The way crosses from the area of chunk 6 5 (z 88 to 103) into that of chunk 6 4 (z 72 to 87).
            Part near = p.part(5, 5);
            assertNotNull(near);
            Rock land = cave(21, 86).fill(103, 24, 95, 103, 25, 95, Blocks.GRAVEL).fill(102, 19, 92, 102, 20, 92, Blocks.AIR).fill(95, 10, 98, 112, 40, 98, Blocks.STONE);
            PartBuilder.Check good = PartBuilder.check(land, run, p, near, type, template, near.area());
            assertNull(good.reason, good.detail);
            List<String> added = new ArrayList<>();
            good.work.in(near.area(), (box, state) -> added.add(box.minX() + " " + box.minY() + "-" + box.maxY() + " " + box.minZ() + " " + state.getBlock().getLocalizedName()));
            assertEquals(2, added.size(), "a roof for the gravel and a floor over the hole: " + added);
            assertTrue(added.stream().anyMatch(a -> a.startsWith("103 24-24 95")) && added.stream().anyMatch(a -> a.startsWith("102 20-20 92")), added.toString());
            Object[][] changes = {{103, 22, 90, Blocks.LAVA, "lava"}, {101, 22, 90, Blocks.WATER, "water"}, {103, 22, 90, Blocks.PLANKS, "other"}, {103, 24, 88, Blocks.LAVA, "lava"}};
            for (Object[] c : changes) {
                Rock changed = cave(21, 86).fill((int) c[0], (int) c[1], (int) c[2], (int) c[0], (int) c[1], (int) c[2], (Block) c[3]);
                PartBuilder.Check there = PartBuilder.check(changed, run, p, near, type, template, near.area());
                assertEquals("ground changed", there.reason);
                assertTrue(there.detail.contains((String) c[4]) && there.detail.contains(c[0] + " " + c[1] + " " + c[2]) && there.detail.contains("the way in"), there.detail);
            }
        }
    }

    @Test
    void theRockAroundThePartMayHoldLogsAndNothingElseThatIsNotSolid() {
        StructureType type = type(spec().cavePath());
        PlacementLedger ledger = ledger();
        Placement p = place(cave(21, 86), type, ledger).placement;
        Part near = p.part(5, 5);
        Template template = type.opened(type.templates().get(0), Collections.singletonList("north"));
        Box space = p.structureSpace().bounds();
        // In its cover, its shell, below it, inside it, and where the way in is dug through the shell.
        int[][] spots = {{101, space.maxY() + 2, 101}, {101, space.minY() + 1, 99}, {101, space.minY() - 1, 101}, {101, space.minY() + 2, 101}, {103, 22, 99}};
        for (int[] at : spots) {
            assertTrue(p.keptSolid().contains(at[0], at[1], at[2]), "the tree cutting leaves the logs there alone");
            for (Block block : new Block[] {Blocks.LOG, Blocks.LOG2, Blocks.STONE, Blocks.AIR, Blocks.WATER, Blocks.LAVA, Blocks.LEAVES}) {
                Rock land = cave(21, 86).fill(at[0], at[1], at[2], at[0], at[1], at[2], block);
                PartBuilder.Check check = PartBuilder.check(land, ledger, p, near, type, template, near.area());
                boolean holds = block == Blocks.LOG || block == Blocks.LOG2 || block == Blocks.STONE;
                assertEquals(holds ? null : "ground changed", check.reason, block + " at " + at[0] + " " + at[1] + " " + at[2] + ": " + check.detail);
            }
        }
    }

    @Test
    void aBoulderInTheMouthOfASurfacePathIsDugAway() {
        for (boolean surface : new boolean[] {true, false}) {
            StructureType type = type(surface ? spec().surfacePath() : spec().cavePath());
            PlacementLedger ledger = ledger();
            Placement p = place(surface ? valley(21, 90) : cave(21, 90), type, ledger).placement;
            Part near = p.part(5, 5);
            Template template = type.opened(type.templates().get(0), Collections.singletonList("north"));
            for (Block block : new Block[] {Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE, Blocks.PLANKS}) {
                Rock land = (surface ? valley(21, 90) : cave(21, 90)).fill(103, 22, 91, 103, 22, 91, block);
                PartBuilder.Check check = PartBuilder.check(land, ledger, p, near, type, template, near.area());
                assertEquals(surface && block != Blocks.PLANKS ? null : "ground changed", check.reason, block + " " + check.detail);
            }
        }
    }

    @Test
    void dirtAboveAWayBecomesRockBecauseTheGameMayTurnItToSandLater() {
        StructureType type = type(spec().cavePath());
        PlacementLedger ledger = ledger();
        Placement p = place(cave(21, 86), type, ledger).placement;
        Part near = p.part(5, 5);
        Rock land = cave(21, 86).fill(95, 19, 88, 112, 30, 97, Blocks.DIRT).fill(95, 10, 98, 112, 40, 98, Blocks.STONE);
        PartBuilder.Check good = PartBuilder.check(land, ledger, p, near, type, type.opened(type.templates().get(0), Collections.singletonList("north")), near.area());
        assertNull(good.reason, good.detail);
        int[] roof = {0};
        good.work.in(near.area(), (box, state) -> {
            assertEquals(Blocks.STONE, state.getBlock(), "soil is never set, a patch of sand would take its place again");
            roof[0] += box.maxY() == 24 ? (box.maxX() - box.minX() + 1) * (box.maxZ() - box.minZ() + 1) : 0;
        });
        int columns = 0;
        for (Box step : p.work().dug()) {
            Box here = step.withinColumns(near.area());
            columns += here == null || here.minZ() > 97 ? 0 : (here.maxX() - here.minX() + 1) * (here.maxZ() - here.minZ() + 1);
        }
        assertEquals(columns, roof[0], "every column of the way below dirt gets a roof");
    }

    @Test
    void aLinedWayGetsItsFloorWallsAndRoofButNeverABlockThatWasBuilt() {
        StructureType type = type(spec().cavePath().waySize(1, 2).wayLining(Blocks.STONEBRICK.getDefaultState()));
        PlacementLedger ledger = ledger();
        Placement p = place(cave(21, 95), type, ledger).placement;
        assertEquals(4, p.work().dug().size());
        Map<BlockPos, IBlockState> set = new HashMap<>();
        p.work().in(Box.between(0, 0, 0, 200, 0, 200), (box, state) -> {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                assertNull(set.put(new BlockPos(box.minX(), y, box.minZ()), state), "each block once");
            }
        });
        assertEquals(4 * (3 * 4 - 2), set.size(), "around a way of 1 by 2");
        for (Box step : p.work().dug()) {
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(step.minX() - 1, step.minY() - 1, step.minZ()), new BlockPos(step.maxX() + 1, step.maxY() + 1, step.minZ()))) {
                assertEquals(!step.contains(at.getX(), at.getY(), at.getZ()), set.containsKey(at), at.toString());
            }
        }
        int side = p.work().dug().get(0).maxX() + 1;
        Box wall = Box.between(side, 0, 90, side + 15, 0, 105);
        assertTrue(WayDigging.in(p.way(), p.work().dug(), wall), "an area with one wall of the lining only");
        assertFalse(WayDigging.in(p.way(), p.work().dug(), wall.offset(1, 0, 0)));
        // The lava came into the place of the wall after the way beside it was dug.
        BlockPos at = new BlockPos(side, 22, 97);
        Rock lava = cave(21, 95).fill(at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ(), Blocks.LAVA);
        assertTrue(WayDigging.wrong(lava, p.way().kind(), p.work().dug(), wall).contains("lava"));
        assertNull(WayDigging.wrong(cave(21, 95), p.way().kind(), p.work().dug(), wall));
        assertNull(WayDigging.wrong(lava, p.way().kind(), p.work().dug(), wall.offset(1, 0, 0)), "an area without a block of the lining");
        Placement bare = place(cave(21, 95), type(spec().cavePath().waySize(1, 2)), ledger()).placement;
        assertFalse(WayDigging.in(bare.way(), bare.work().dug(), wall));
        Rock built = cave(21, 95).fill(102, 21, 98, 102, 21, 98, Blocks.PLANKS);
        Set<BlockPos> there = new HashSet<>();
        WayDigging.work(built, p.way(), p.work().dug(), null).in(Box.between(0, 0, 0, 200, 0, 200), (box, state) -> {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                there.add(new BlockPos(box.minX(), y, box.minZ()));
            }
        });
        assertFalse(there.contains(new BlockPos(102, 21, 98)));
        assertEquals(set.size() - 1, there.size());
        PlacementLedger later = LedgerTestAccess.reloaded(ledger);
        assertEquals(Blocks.STONEBRICK.getDefaultState(), later.get(p.id()).way().lining());
        assertEquals(LedgerTestAccess.write(ledger), LedgerTestAccess.write(later));
    }

    @Test
    void whatWasDugMustStayOpenAndIsKeptFromDecoration() {
        StructureType type = type(spec().cavePath());
        CandidatePlanner.Outcome o = place(cave(21, 86), type, ledger());
        Placement p = o.placement;
        Map<BlockPos, IBlockState> world = new HashMap<>();
        BuiltBlocks built = BuiltBlocks.of(o.template, p);
        Box columns = built.columns();
        assertTrue(columns.minZ() <= 87, "the way belongs to what was built");
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                built.in(cx, cz).forEach((x, y, z, state) -> world.put(new BlockPos(x, y, z), state));
            }
        }
        assertNull(changed(o.template, p, world));
        world.put(new BlockPos(103, 22, 90), Blocks.DIRT.getDefaultState());
        assertTrue(changed(o.template, p, world).contains("103 22 90"));
        assertTrue(DecorationShield.guards(p, Box.between(103, 22, 88, 103, 22, 88)), "a cell of the way");
        assertTrue(DecorationShield.guards(p, Box.between(103, 25, 88, 103, 25, 88)), "above its roof");
        assertFalse(DecorationShield.guards(p, Box.between(103, 22, 84, 103, 22, 84)), "in the cave");
        assertFalse(DecorationShield.guards(p, Box.between(109, 22, 90, 109, 22, 90)), "beside the way");
    }

    @Nullable
    private static String changed(Template template, Placement p, Map<BlockPos, IBlockState> world) {
        return BuiltBlocks.changed(template, p, template.blocks().size(), at -> true, new BuiltBlocks.Blocks() {
            @Override
            public Block at(BlockPos pos) {
                return world.getOrDefault(pos, Blocks.AIR.getDefaultState()).getBlock();
            }

            @Override
            public boolean air(BlockPos pos) {
                return at(pos) == Blocks.AIR;
            }
        });
    }

    /** The search against every course there is, on land full of holes, lava, sand and built blocks. */
    @Test
    void theSearchFindsAWayExactlyWhenThereIsOneAndTheShortest() {
        int found = 0;
        int none = 0;
        int uneven = 0;
        Rotation[] turns = Rotation.values();
        for (int seed = 0; seed < 400; seed++) {
            Random random = new Random(seed);
            int width = 1 + random.nextInt(3);
            int height = 2 + random.nextInt(2);
            StructureType type = type(spec().cavePath(6).waySize(width, height));
            Rock land = new Rock();
            for (int i = 0; i < 9; i++) {
                blob(land, random, 5, Blocks.AIR);
            }
            for (int i = 0; i < 14; i++) {
                blob(land, random, 1, new Block[] {Blocks.LAVA, Blocks.WATER, Blocks.PLANKS, Blocks.GRAVEL, Blocks.SAND}[random.nextInt(5)]);
            }
            Rotation turn = turns[random.nextInt(4)];
            SiteMode.Spot spot = new SiteMode.Spot(UndergroundMode.INSTANCE, type, type.templates().get(0), turn, 100, 100, 0, false);
            WaySearch.Way way = new WaySearch(land, spot, area -> Collections.emptyList(), 20, 20).at(20);
            Set<Long> read = new HashSet<>();
            for (com.mahghuuuls.structureabstractions.definition.Door door : spot.view.doors()) {
                Box lane = door.lane(spot.view.whole(), width, 7);
                for (int x = lane.minX() - 1; door.kind().equals("way_in") && x <= lane.maxX() + 1; x++) {
                    for (int z = lane.minZ() - 1; z <= lane.maxZ() + 1; z++) {
                        read.add(CandidatePlannerTest.FakeTerrain.key(100 + x >> 4, 100 + z >> 4));
                    }
                }
            }
            int shortest = Math.min(shortest(land, read, spot, "north", width, height), shortest(land, read, spot, "south", width, height));
            String where = "seed " + seed + " turned " + turn;
            if (way == null) {
                assertEquals(Integer.MAX_VALUE, shortest, where);
                none++;
                continue;
            }
            found++;
            assertEquals(shortest, way.dug.size(), where);
            for (Box step : way.dug) {
                uneven += step.minY() == way.dug.get(0).minY() ? 0 : 1;
            }
            assertWalkable(land, way, where);
            assertNull(WayDigging.wrong(land, way.record.kind(), way.dug, Box.between(0, 0, 0, 200, 0, 200)), where);
        }
        assertTrue(found > 60 && none > 60 && uneven > 30, "the land has both: " + found + " " + none + " " + uneven);
    }

    /** A ball of a block near the crypt, outside its shell. */
    private static void blob(Rock land, Random random, int size, Block block) {
        int x = 88 + random.nextInt(31);
        int y = 15 + random.nextInt(14);
        int z = 88 + random.nextInt(31);
        int r = 1 + random.nextInt(size);
        for (BlockPos p : BlockPos.getAllInBox(new BlockPos(x - r, y - r, z - r), new BlockPos(x + r, y + r, z + r))) {
            boolean crypt = p.getX() >= 99 && p.getX() <= 107 && p.getZ() >= 99 && p.getZ() <= 107 && p.getY() >= 19 && p.getY() <= 28;
            if (!crypt && p.distanceSq(x, y, z) <= r * r) {
                land.put.put(p, block.getDefaultState());
            }
        }
    }

    /** The length of the shortest course from a door by trying all of them; written apart from the search. */
    private static int shortest(Rock land, Set<Long> read, SiteMode.Spot spot, String name, int width, int height) {
        com.mahghuuuls.structureabstractions.definition.Door door = spot.view.doors().stream().filter(d -> d.name().equals(name)).findFirst().get();
        Box lane = door.lane(spot.view.whole(), width, 8).offset(100, 20, 100);
        int dx = Integer.signum(lane.minX() > 106 ? 1 : lane.maxX() < 100 ? -1 : 0);
        int dz = Integer.signum(lane.minZ() > 106 ? 1 : lane.maxZ() < 100 ? -1 : 0);
        int best = Integer.MAX_VALUE;
        for (int length = 1; length <= 6 && best == Integer.MAX_VALUE; length++) {
            int courses = (int) Math.pow(3, length - 1);
            for (int course = 0; course < courses && best == Integer.MAX_VALUE; course++) {
                int[] floors = new int[length];
                floors[0] = lane.minY();
                for (int i = 1, rest = course; i < length; i++, rest /= 3) {
                    floors[i] = floors[i - 1] + rest % 3 - 1;
                }
                if (sound(land, read, lane, dx, dz, floors, width, height)) {
                    best = length;
                }
            }
        }
        return best;
    }

    /** The columns of a step, from the lane's columns and the direction out. */
    private static Box step(Box lane, int dx, int dz, int i) {
        int x = dx > 0 ? lane.minX() + i : lane.maxX() - i;
        int z = dz > 0 ? lane.minZ() + i : lane.maxZ() - i;
        return dx != 0 ? Box.between(x, 0, lane.minZ(), x, 0, lane.maxZ()) : Box.between(lane.minX(), 0, z, lane.maxX(), 0, z);
    }

    private static boolean sound(Rock land, Set<Long> read, Box lane, int dx, int dz, int[] floors, int width, int height) {
        for (int i = 0; i < floors.length; i++) {
            Box at = step(lane, dx, dz, i);
            int top = floors[i] + height - 1;
            if (i > 0 && floors[i - 1] > floors[i] || i + 1 < floors.length && floors[i + 1] > floors[i]) {
                top++;
            }
            for (int x = at.minX(); x <= at.maxX(); x++) {
                for (int z = at.minZ(); z <= at.maxZ(); z++) {
                    for (int y = floors[i]; y <= top; y++) {
                        Block there = land.block(x, y, z).getBlock();
                        if (there != Blocks.AIR && there != Blocks.STONE && there != Blocks.SAND && there != Blocks.GRAVEL) {
                            return false;
                        }
                        for (BlockPos near : BlockPos.getAllInBox(new BlockPos(x - 1, y - 1, z - 1), new BlockPos(x + 1, y + 1, z + 1))) {
                            Block beside = land.block(near.getX(), near.getY(), near.getZ()).getBlock();
                            if (beside == Blocks.LAVA || beside == Blocks.WATER) {
                                return false;
                            }
                        }
                    }
                    boolean ground = false;
                    for (int y = floors[i] - 1; y >= floors[i] - 4; y--) {
                        ground |= ground(land, x, y, z);
                    }
                    if (!ground) {
                        return false;
                    }
                }
            }
        }
        int last = floors.length - 1;
        Box out = step(lane, dx, dz, last + 1);
        int x = out.minX() + (dx != 0 ? 0 : (width - 1) / 2);
        int z = out.minZ() + (dx != 0 ? (width - 1) / 2 : 0);
        int f = floors[last];
        boolean ground = ground(land, x, f - 1, z) || land.isAir(x, f - 1, z) && ground(land, x, f - 2, z);
        return land.isAir(x, f, z) && land.isAir(x, f + 1, z) && ground && dryCave(land, read, new BlockPos(x, f, z), dx, dz);
    }

    private static boolean ground(Rock land, int x, int y, int z) {
        Block there = land.block(x, y, z).getBlock();
        return there == Blocks.STONE || (there == Blocks.SAND || there == Blocks.GRAVEL) && ground(land, x, y - 1, z);
    }

    private static boolean wet(Rock land, BlockPos at) {
        Block there = land.block(at.getX(), at.getY(), at.getZ()).getBlock();
        return there == Blocks.WATER || there == Blocks.LAVA;
    }

    /** At least 64 blocks of air hang together in front of the end, and no liquid can run in from within 8 blocks of it. */
    private static boolean dryCave(Rock land, Set<Long> read, BlockPos start, int dx, int dz) {
        int size = 0;
        for (int around : new int[] {8, 1000}) {
            Set<BlockPos> seen = new HashSet<>(Collections.singleton(start));
            Deque<BlockPos> next = new ArrayDeque<>(seen);
            while (!next.isEmpty()) {
                BlockPos at = next.poll();
                for (BlockPos to : new BlockPos[] {at.up(), at.down(), at.north(), at.south(), at.east(), at.west()}) {
                    if (!read.contains(CandidatePlannerTest.FakeTerrain.key(to.getX() >> 4, to.getZ() >> 4))) {
                        continue;
                    }
                    if (around == 8 && to.getY() >= start.getY() && wet(land, to)) {
                        return false;
                    }
                    BlockPos away = to.subtract(start);
                    if (away.getX() * dx + away.getZ() * dz >= 0 && Math.abs(away.getX()) <= around && Math.abs(away.getY()) <= around && Math.abs(away.getZ()) <= around
                            && land.isAir(to.getX(), to.getY(), to.getZ()) && seen.add(to)) {
                        next.add(to);
                    }
                }
                BlockPos above = at.up();
                while (land.block(above.getX(), above.getY(), above.getZ()).getBlock() == Blocks.SAND || land.block(above.getX(), above.getY(), above.getZ()).getBlock() == Blocks.GRAVEL) {
                    above = above.up();
                }
                if (around == 8 && wet(land, above)) {
                    return false;
                }
            }
            size = seen.size();
        }
        return size >= 64;
    }

    /** Digs and sets the way, then walks a player of two blocks from the cave to the door, at most one block up at a time. */
    private static void assertWalkable(Rock land, WaySearch.Way way, String where) {
        Rock after = new Rock();
        after.put.putAll(land.put);
        for (Box step : way.dug) {
            after.fill(step.minX(), step.minY(), step.minZ(), step.maxX(), step.maxY(), step.maxZ(), Blocks.AIR);
        }
        WayDigging.work(land, way.record, way.dug, null).in(Box.between(0, 0, 0, 200, 0, 200), (box, state) -> after.fill(box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ(), state.getBlock()));
        for (Box step : way.dug) {
            for (int x = step.minX(); x <= step.maxX(); x++) {
                for (int z = step.minZ(); z <= step.maxZ(); z++) {
                    assertTrue(ground(after, x, step.minY() - 1, z) || !after.isAir(x, step.minY() - 1, z), where + ": ground under every step");
                    Block roof = after.block(x, step.maxY() + 1, z).getBlock();
                    assertTrue(roof != Blocks.SAND && roof != Blocks.GRAVEL, where + ": nothing falls into the way");
                }
            }
        }
        Box last = way.dug.get(way.dug.size() - 1);
        int out = way.record.direction().getXOffset() != 0 ? (last.sizeZ() - 1) / 2 : (last.sizeX() - 1) / 2;
        int x = way.record.direction().getXOffset() != 0 ? last.minX() + way.record.direction().getXOffset() : last.minX() + out;
        int z = way.record.direction().getXOffset() != 0 ? last.minZ() + out : last.minZ() + way.record.direction().getZOffset();
        int y = last.minY();
        if (after.isAir(x, y - 1, z)) {
            y--;
        }
        for (int i = way.dug.size() - 1; i >= 0; i--) {
            Box step = way.dug.get(i);
            x -= way.record.direction().getXOffset();
            z -= way.record.direction().getZOffset();
            assertTrue(step.minY() - y <= 1, where + ": no step is higher than one");
            if (step.minY() > y) {
                assertTrue(after.isAir(x + way.record.direction().getXOffset(), y + 2, z + way.record.direction().getZOffset()), where + ": room to jump");
            }
            for (int up = 0; up < 2; up++) {
                assertTrue(after.isAir(x, Math.max(y, step.minY()) + up, z), where + ": room to walk in");
            }
            y = step.minY();
        }
    }
}
