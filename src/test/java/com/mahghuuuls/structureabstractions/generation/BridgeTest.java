package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.function.IntBinaryOperator;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** A structure joined from several pieces: its blocks, markers, records and what a type of pieces refuses; and the gaps a bridge is built over. */
class BridgeTest {

    private static final ResourceLocation BRIDGE = new ResourceLocation("test:bridge");
    private static final ResourceLocation END = new ResourceLocation("test:end");
    private static final ResourceLocation MIDDLE = new ResourceLocation("test:middle");
    private static final ResourceLocation FAR = new ResourceLocation("test:far");
    private static final String LAMP = "{\"format\": 1, \"ground_level\": 1, \"markers\": [{\"name\": \"lamp\", \"pos\": [4, 1, 1], \"facing\": \"east\"}]}";
    private static final String LEVEL = "{\"format\": 1, \"ground_level\": 1, \"clear\": [[[1,2,0],[3,3,2]]]}";

    private final BlockFiles files = new BlockFiles().put("test:end", 5, 4, 6, LEVEL).put("test:middle", 5, 2, 4, LAMP).put("test:far", 5, 5, 7, LEVEL);
    private final List<String> warnings = new ArrayList<>();
    /** The ground on both sides of a gap, and in it. */
    private static final int DECK = 64;
    private static final int LOW = 40;
    private long nextId = 1;
    private final PlacementLedger ledger = new PlacementLedger(0, new PlacementLedger.IdSource() {
        @Override
        public long next() {
            return nextId++;
        }

        @Override
        public void keepAbove(long usedId) {
        }
    }, () -> { });

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private DefinitionRegistry start(StructureTypeSpec.Builder spec, PackTemplates packs) {
        warnings.clear();
        DefinitionRegistry registry = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message) {
                warnings.add(message);
            }
        });
        registry.register(BRIDGE, spec.build());
        registry.closeAndLoad(files, files, packs);
        return registry;
    }

    private DefinitionRegistry start(StructureTypeSpec.Builder spec) {
        return start(spec, new PackTemplates(new File("no-such-folder")));
    }

    private static StructureTypeSpec.Builder spec() {
        return StructureTypeSpec.builder().bridge(END, MIDDLE, FAR, 20).onMarker("lamp", c -> { });
    }

    /** Why the type cannot be used; one WARN line says the same. */
    private String refused(StructureTypeSpec.Builder spec) {
        StructureType type = start(spec).get(BRIDGE);
        assertFalse(type.enabled());
        String why = String.join("; ", type.disabledReasons());
        assertTrue(warnings.get(warnings.size() - 1).contains(why), warnings.toString());
        return why;
    }

    @Test
    void theLongestBridgeKeepsTheLengthTheAuthorAllows() {
        StructureType type = start(spec()).get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        // 6 + 7 for the ends, so 51 blocks are left for middles of 4.
        assertEquals(12, type.bridge().mostMiddles());
        assertEquals(61, type.bridge().longest().sizeZ());
        assertEquals(61, type.largestSide());
        assertTrue(type.builtInParts());
        // The ends are small, so the size defaults are those of a small structure.
        assertEquals(2, type.maxGroundVariation());
        assertEquals(4, type.foundationDepth());
        assertEquals(3, start(spec().bridgeLength(25)).get(BRIDGE).bridge().mostMiddles());
        assertEquals(20, start(spec().bridgeLength(128)).get(BRIDGE).bridge().mostMiddles(), "the author's own number counts too");
        assertEquals(1, start(spec().bridgeLength(17)).get(BRIDGE).bridge().mostMiddles());
        assertEquals("bridge of test:end, 1 to 1 times test:middle and test:far, 17 to 17 long", start(spec().bridgeLength(17)).get(BRIDGE).contents());
        assertEquals("bridge is 17 blocks long with one middle; bridgeLength allows 16", refused(spec().bridgeLength(16)));
        assertEquals("bridgeLength 129 is outside 1 to 128", refused(spec().bridgeLength(129)));
        assertEquals("bridge of at most 0 middles is not possible; it needs 1 or more", refused(StructureTypeSpec.builder().bridge(END, MIDDLE, FAR, 0)));
    }

    @Test
    void piecesThatDoNotFitTogetherDisableTheType() {
        assertEquals("it has both templates and the pieces of a bridge; a type has either templates or pieces", refused(spec().template(END)));
        files.put("test:middle", 7, 2, 4, LAMP);
        assertEquals("the pieces of a bridge need the same width, but test:end is wide 5, test:middle is wide 7, test:far is wide 5", refused(spec()));
        files.put("test:middle", 5, 2, 4, null);
        assertEquals("the pieces of a bridge need the same ground level, but test:end is at level 1, test:middle is at level 0, test:far is at level 1", refused(spec()));
        files.remove("test:middle");
        assertTrue(refused(spec()).contains("test:middle"), refused(spec()));
        assertNull(start(spec()).get(BRIDGE).bridge());
    }

    @Test
    void theBlocksOfEveryPieceLieInItsPlaceAndNoFoundationGoesBelowAMiddle() {
        StructureType type = start(spec()).get(BRIDGE);
        Template three = type.bridge().template(3);
        assertEquals(END, three.id());
        assertEquals(Box.ofSize(0, 0, 0, 5, 5, 25), three.bounds());
        assertEquals(1, three.declarations().groundLevel());
        int solid = 0;
        for (TemplateBlock b : three.blocks()) {
            solid += b.air() ? 0 : 1;
        }
        assertEquals(5 * 4 * 6 + 3 * 5 * 2 * 4 + 5 * 5 * 7, solid);
        TreeSet<Integer> rows = new TreeSet<>();
        for (FloorColumn c : three.view(Rotation.NONE).floorColumns()) {
            rows.add(c.z());
        }
        assertEquals(new TreeSet<>(Arrays.asList(0, 1, 2, 3, 4, 5, 18, 19, 20, 21, 22, 23, 24)), rows);
        assertTrue(three.declarations().clear().contains(2, 3, 20), "the clear space of the far end moved with it");
        assertFalse(three.structureSpace().contains(2, 3, 8), "nothing above a middle belongs to the bridge");
        for (int middles = 1; middles <= 12; middles++) {
            assertEquals(13 + 4 * middles, type.bridge().template(middles).sizeZ());
            assertEquals(type.bridge().length(middles), type.bridge().template(middles).sizeZ());
        }
    }

    @Test
    void aBlockWithDataIsTurnedAsIfItsPieceStoodThereAlone() {
        // Different on every side, so a wrong turn is seen.
        files.put("test:mixed", 4, 3, 6, null, "0,1,0 skull[facing=up]", "1,1,0 air", "2,1,0 chest[facing=east]", "3,1,0 air", "0,1,1 standing_sign[rotation=5]", "1,1,1 air",
                "2,1,1 oak_stairs[facing=west]", "3,1,1 air", "0,2,0 air", "2,2,0 air", "0,2,1 air", "2,2,1 air", "1,1,2 log[axis=x]");
        ResourceLocation mixed = new ResourceLocation("test:mixed");
        Template file = start(StructureTypeSpec.builder().template(mixed)).get(BRIDGE).templates().get(0);
        int skulls = 0;
        for (Rotation turn : Rotation.values()) {
            Assembly made = Assembly.of(Arrays.asList(piece(file, 0, 0, Rotation.NONE), piece(file, 0, 6, turn)));
            Template joined = made.join(p -> file);
            for (Rotation whole : Rotation.values()) {
                SmallWorld both = new SmallWorld();
                write(both, joined, whole, 20, 20);
                SmallWorld alone = new SmallWorld();
                TemplateTransform to = joined.transform(whole, 20, 10, 20);
                Box first = to.toWorld(Box.ofSize(0, 0, 0, 4, 3, 6));
                Box second = to.toWorld(Box.ofSize(0, 0, 6, turn.rotatedSizeX(4, 6), 3, turn.rotatedSizeZ(4, 6)));
                write(alone, file, whole, first.minX(), first.minZ());
                write(alone, file, turn.then(whole), second.minX(), second.minZ());
                for (BlockPos at : BlockPos.getAllInBox(new BlockPos(18, 9, 18), new BlockPos(36, 14, 36))) {
                    assertEquals(alone.getBlockState(at), both.getBlockState(at), at + " turned " + turn + " in " + whole);
                    assertEquals(data(alone, at), data(both, at), at + " turned " + turn + " in " + whole);
                    skulls += both.getBlockState(at).getBlock() == Blocks.SKULL ? 1 : 0;
                }
            }
        }
        assertEquals(32, skulls);
    }

    @Test
    void aMarkerTurnsWithItsPiece() {
        files.put("test:mixed", 4, 3, 6, "{\"format\": 1, \"markers\": [{\"name\": \"flag\", \"pos\": [0, 1, 1], \"facing\": \"east\"}]}");
        Template file = start(StructureTypeSpec.builder().template(new ResourceLocation("test:mixed")).onMarker("flag", c -> { })).get(BRIDGE).templates().get(0);
        String[] facing = {"at 0 1 7 facing east", "at 4 1 6 facing south", "at 3 1 10 facing west", "at 1 1 9 facing north"};
        for (Rotation turn : Rotation.values()) {
            Template joined = Assembly.of(Arrays.asList(piece(file, 0, 0, Rotation.NONE), piece(file, 0, 6, turn))).join(p -> file);
            List<String> told = new ArrayList<>();
            for (Marker m : joined.declarations().markers()) {
                told.add(m.name() + " at " + m.x() + " " + m.y() + " " + m.z() + " facing " + net.minecraft.util.EnumFacing.byHorizontalIndex(m.facingIndex()));
            }
            assertEquals("[1/flag at 0 1 1 facing east, 2/flag " + facing[turn.quarterTurns()] + "]", told.toString());
        }
    }

    private static Assembly.Piece piece(Template file, int x, int z, Rotation turn) {
        return new Assembly.Piece(file.id(), Assembly.Source.JAR, file.identity(), Collections.<String>emptyList(), x, 0, z, turn, true);
    }

    private static void write(SmallWorld world, Template template, Rotation rotation, int x, int z) {
        BlockWriter writer = BlockWriter.blockByBlock(world);
        for (TemplateBlock block : template.blocks()) {
            if (!block.air()) {
                writer.write(new BlockPos.MutableBlockPos(), block, template.transform(rotation, x, 10, z), true);
            }
        }
    }

    private static NBTTagCompound data(SmallWorld world, BlockPos at) {
        TileEntity tile = world.getTileEntity(at);
        return tile == null ? null : tile.writeToNBT(new NBTTagCompound());
    }

    @Test
    void everyMarkerKeepsItsNameAndTellsItsPiece() {
        StructureType type = start(spec()).get(BRIDGE);
        for (Rotation r : Rotation.values()) {
            int x = 200 * (int) nextId;
            CandidatePlannerTest.FakeTerrain land = gap(type, r, x, 8, 12);
            CandidatePlanner.Outcome made = planner().evaluateTest(land, ledger, type, x, 8, r);
            assertNull(made.reason, made.detail);
            Placement p = made.placement;
            assertEquals(5, p.assembly().pieces().size());
            assertEquals(BRIDGE, p.structureType());
            List<String> told = new ArrayList<>();
            for (Marker m : MarkerHandoff.markersAt(made.template, p)) {
                MarkerContext c = MarkerHandoff.context(null, p, m);
                assertEquals("lamp", c.marker());
                assertEquals(MIDDLE, c.piece());
                BlockPos from = c.pos().add(-p.anchorX(), -p.anchorY(), -p.anchorZ());
                told.add(m.name() + " copy " + c.copy() + " facing " + c.facing() + " at " + from.getX() + " " + from.getZ());
            }
            String[] turned = {"east at 4 7,east at 4 11,east at 4 15", "south at 17 4,south at 13 4,south at 9 4", "west at 0 17,west at 0 13,west at 0 9",
                    "north at 7 0,north at 11 0,north at 15 0"};
            List<String> expected = new ArrayList<>();
            String[] each = turned[r.quarterTurns()].split(",");
            for (int i = 0; i < 3; i++) {
                expected.add((i + 2) + "/lamp copy " + i + " facing " + each[i]);
            }
            assertEquals(expected, told, "turned " + r);
        }
        assertEquals("lamp", type.templates().get(0).assembly().markerName("2/lamp", END).name);
        // A marker of a structure of one file can have such a name itself.
        assertEquals("2/lamp", Assembly.PLAIN.markerName("2/lamp", END).name);
        assertEquals(END, Assembly.PLAIN.markerName("2/lamp", END).piece);
        assertEquals("99/lamp", type.templates().get(0).assembly().markerName("99/lamp", END).name);
    }

    private static CandidatePlanner planner() {
        return new CandidatePlanner(new GenerationStats(), null, null, null, null, null, null, null, new ServerRunRules(null, null, null));
    }

    @Test
    void anUpdateThatChangesAPieceStopsAHalfBuiltBridgeAndNamesTheFile() {
        StructureType type = start(spec()).get(BRIDGE);
        Placement p = planner().evaluateTest(gap(type, Rotation.CLOCKWISE_90, 8, 8, 12), ledger, type, 8, 8, Rotation.CLOCKWISE_90).placement;
        assertFalse(p.completed());
        Template again = new PlacedTemplates(start(spec())).same(p);
        assertNotNull(again);
        assertEquals(p.templateIdentity(), again.identity());
        assertEquals(p.templateIdentity(), new PlacedTemplates(start(spec().bridgeLength(30))).same(p).identity(), "another length later does not matter");
        files.put("test:middle", 5, 2, 4, LAMP, "0,0,0 planks");
        PlacedTemplates.Found changed = new PlacedTemplates(start(spec())).find(p);
        assertEquals("template changed", changed.reason);
        assertEquals("its template test:middle is not the one it was planned with", changed.detail);
        files.remove("test:middle");
        files.put("test:other", 5, 2, 4, LAMP);
        PlacedTemplates.Found gone = new PlacedTemplates(start(StructureTypeSpec.builder().bridge(END, new ResourceLocation("test:other"), FAR, 9))).find(p);
        assertEquals("missing definition", gone.reason);
        assertTrue(gone.detail.contains("test:middle is not there"), gone.detail);
    }

    @Test
    void theNumberOfAListCountsPlaceTurnAndWhetherAPieceStands() {
        java.util.Set<Long> numbers = new java.util.HashSet<>();
        for (int x : new int[] {0, 5}) {
            for (int z : new int[] {4, 6}) {
                for (Rotation turn : Rotation.values()) {
                    for (boolean stands : new boolean[] {true, false}) {
                        Assembly.Piece first = new Assembly.Piece(END, Assembly.Source.JAR, 1, Collections.<String>emptyList());
                        Assembly made = Assembly.of(Arrays.asList(first, new Assembly.Piece(END, Assembly.Source.JAR, 1, Collections.<String>emptyList(), x, 0, z, turn, stands)));
                        numbers.add(made.identity());
                    }
                }
            }
        }
        assertEquals(32, numbers.size());
    }

    @Test
    void oneNameCanStandForAFileInAJarAndOneOfAPack(@TempDir Path folder) throws IOException {
        BlockFiles pack = new BlockFiles().put("test:middle", 5, 3, 2, LAMP.replace("lamp", "banner"), "0,0,0 planks");
        Files.createDirectories(folder.resolve("test"));
        for (String ending : new String[] {".nbt", ".sa.json"}) {
            try (InputStream in = pack.open(MIDDLE, ending)) {
                Files.copy(in, folder.resolve("test").resolve("middle" + ending));
            }
        }
        // The same name as an end from the jar and as the middle from the pack folder.
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().bridge(PieceFile.jar(MIDDLE), PieceFile.pack(MIDDLE), PieceFile.jar(MIDDLE), 4)
                .onMarker("lamp", c -> { }).onMarker("banner", c -> { });
        DefinitionRegistry registry = start(spec, new PackTemplates(folder.toFile()));
        StructureType type = registry.get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(4 + 4 * 2 + 4, type.bridge().longest().sizeZ());
        IBlockState planks = Blocks.PLANKS.getDefaultState();
        List<Integer> rows = new ArrayList<>();
        for (TemplateBlock b : type.bridge().longest().blocks()) {
            if (b.state() == planks) {
                rows.add(b.z());
            }
        }
        assertEquals(Arrays.asList(4, 6, 8, 10), rows);
        Placement p = planner().evaluateTest(land(type, Rotation.NONE, 8, 8, (i, row) -> row >= 4 && row < 9 ? LOW : DECK), ledger, type, 8, 8, Rotation.NONE).placement;
        Template again = new PlacedTemplates(start(spec, new PackTemplates(folder.toFile()))).same(p);
        assertNotNull(again);
        assertEquals(14, again.sizeZ());
        List<String> markers = new ArrayList<>();
        for (Marker m : MarkerHandoff.markersAt(again, p)) {
            markers.add(p.markerName(m.name()).name + p.markerName(m.name()).copy);
        }
        // The copy counts all pieces of that name, so name and copy together mean one piece.
        assertEquals(Arrays.asList("lamp0", "banner1", "banner2", "banner3", "lamp4"), markers);
        assertNotEquals(type.bridge().first(), type.bridge().middle());
    }

    /** Land under the longest bridge at the anchor, by the column across it and the row along it, the first row under the first end. */
    private static CandidatePlannerTest.FakeTerrain land(StructureType type, Rotation r, int x, int z, IntBinaryOperator ground) {
        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
        TemplateTransform to = longest(type, r, x, z);
        for (int row = 0; row < type.bridge().longest().sizeZ(); row++) {
            for (int i = 0; i < type.bridge().longest().sizeX(); i++) {
                land.ground.put(CandidatePlannerTest.FakeTerrain.key(to.worldX(i, row), to.worldZ(i, row)), ground.applyAsInt(i, row));
            }
        }
        return land;
    }

    private static TemplateTransform longest(StructureType type, Rotation r, int x, int z) {
        return type.bridge().longest().transform(r, x, 0, z);
    }

    /** A gap so many rows wide right behind the first end. */
    private static CandidatePlannerTest.FakeTerrain gap(StructureType type, Rotation r, int x, int z, int wide) {
        return land(type, r, x, z, (i, row) -> row >= 6 && row < 6 + wide ? LOW : DECK);
    }

    private static CandidatePlanner.Outcome ask(CandidatePlannerTest.FakeTerrain land, StructureType type) {
        return planner().evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 0, 0, Rotation.NONE);
    }

    /** The bridge over land in the unturned direction. */
    private static Placement over(StructureType type, IntBinaryOperator ground) {
        CandidatePlanner.Outcome made = ask(land(type, Rotation.NONE, 0, 0, ground), type);
        assertNotNull(made.placement, made.reason + " " + made.detail);
        assertEquals(StructureTypeSpec.PlacementMode.BRIDGE, made.placement.mode());
        return made.placement;
    }

    private static int middles(Placement p) {
        return p.assembly().pieces().size() - 2;
    }

    private static void refused(RejectionReason reason, String part, CandidatePlannerTest.FakeTerrain land, StructureType type) {
        CandidatePlanner.Outcome made = ask(land, type);
        assertEquals(reason, made.reason, made.detail);
        assertTrue(part == null || made.detail.contains(part), made.detail);
    }

    private static void refused(String part, StructureType type, IntBinaryOperator ground) {
        refused(RejectionReason.TERRAIN, part, land(type, Rotation.NONE, 0, 0, ground), type);
    }

    @Test
    void theFewestMiddlesAreTakenWithTheFirstEndInItsPlaceInEveryTurn() {
        StructureType type = start(spec()).get(BRIDGE);
        for (Rotation r : Rotation.values()) {
            for (int[] e : new int[][] {{5, 2}, {8, 2}, {9, 3}, {12, 3}, {13, 4}, {47, 12}, {48, 12}}) {
                CandidatePlanner.Outcome made = planner().evaluateTest(gap(type, r, 100, 60, e[0]), LedgerTestAccess.ledgerForRequests(0), type, 100, 60, r);
                Placement p = made.placement;
                assertNotNull(p, made.reason + " " + made.detail);
                assertEquals(e[1], middles(p), e[0] + " wide, turned " + r);
                assertEquals(DECK - 1, p.anchorY());
                assertEquals(longest(type, r, 100, 60).toWorld(Box.ofSize(0, 0, 0, 5, 1, 6)),
                        made.template.transform(r, p.anchorX(), 0, p.anchorZ()).toWorld(Box.ofSize(0, 0, 0, 5, 1, 6)), "the first end, turned " + r);
                assertTrue(p.builtInParts());
            }
            assertEquals(RejectionReason.TERRAIN, planner().evaluateTest(gap(type, r, 100, 60, 49), LedgerTestAccess.ledgerForRequests(0), type, 100, 60, r).reason);
        }
        refused("no ground for its second end within 61 blocks", type, (i, row) -> row < 6 ? DECK : LOW);
    }

    @Test
    void aGapIsFiveRowsAndFourBlocksDeepAndBeginsWithinTheFirstMiddle() {
        StructureType type = start(spec()).get(BRIDGE);
        refused("no gap begins", type, (i, row) -> DECK);
        refused("no gap of 5 blocks", type, (i, row) -> row >= 6 && row < 10 ? LOW : DECK);
        assertEquals(2, middles(over(type, (i, row) -> row >= 6 && row < 11 ? DECK - 4 : DECK)));
        refused("no gap of 5 blocks and 4 deep", type, (i, row) -> row >= 6 && row < 11 ? DECK - 3 : DECK);
        refused("no gap of 5 blocks", type, (i, row) -> row >= 6 && row < 11 && !(i == 3 && row == 8) ? LOW : DECK);
        assertEquals(2, middles(over(type, (i, row) -> row >= 9 && row < 14 ? LOW : DECK)));
        refused("no gap begins within 4 blocks", type, (i, row) -> row >= 10 && row < 16 ? LOW : DECK);
        // Low enough for a gap below a deck two higher, which this bridge does not have; its own gap comes later.
        refused("no gap of 5 blocks and 4 deep begins within 4 blocks", type, (i, row) -> row >= 14 && row < 20 ? LOW : row >= 6 && row < 14 ? DECK - 2 : DECK);
        // A rock in the middle of a wide gap is no far side, and nothing stands on it.
        assertEquals(6, middles(over(type, (i, row) -> row >= 6 && row < 30 && !(row > 15 && row < 19) ? LOW : DECK)));
    }

    @Test
    void waterLavaAndNothingAreGapsButNoGroundForAnEnd() {
        StructureType type = start(spec()).get(BRIDGE);
        assertEquals(3, middles(over(type, (i, row) -> row >= 6 && row < 18 ? 0 : DECK)), "nothing below, as in the End");
        CandidatePlannerTest.FakeTerrain river = land(type, Rotation.NONE, 0, 0, (i, row) -> DECK);
        for (int i = 0; i < 5; i++) {
            for (int row = 6; row < 18; row++) {
                river.liquid.add(CandidatePlannerTest.FakeTerrain.key(i, row));
            }
        }
        assertEquals(3, middles(ask(river, type).placement));
        // One wet column further on: the next length has a dry end.
        river.liquid.add(CandidatePlannerTest.FakeTerrain.key(4, 18));
        assertEquals(4, middles(ask(river, type).placement));
        // A river that stands higher than the deck would be.
        river.ground.put(CandidatePlannerTest.FakeTerrain.key(2, 9), DECK + 1);
        refused(RejectionReason.TERRAIN, "blocked at 2 65 9", river, type);
        river.ground.put(CandidatePlannerTest.FakeTerrain.key(2, 9), DECK);
        river.liquid.add(CandidatePlannerTest.FakeTerrain.key(0, 5));
        refused(RejectionReason.LIQUID, "first end", river, type);
    }

    @Test
    void anEndNeverStandsOnTheFloorOfTheGap() {
        // A valley just as deep as the ends may differ: it is a gap, so the bridge goes on to the far bank.
        for (int variation : new int[] {4, 6}) {
            StructureType type = start(spec().maxGroundVariation(variation).foundationDepth(8)).get(BRIDGE);
            int floor = DECK - variation;
            assertEquals(6, middles(over(type, (i, row) -> row >= 6 && row < 30 ? floor : DECK)), "variation " + variation);
            // The first end in the valley and the second one on a terrace.
            refused("an end would stand 4 or more blocks below", type, (i, row) -> row < 11 ? floor : DECK);
            // One column of the bank under each row of the end is enough.
            assertEquals(2, middles(over(type, (i, row) -> row >= 6 && (row < 14 || i < 4) ? floor : DECK)));
        }
    }

    @Test
    void aRiverIsCrossedInWorldGenerationWhetherItsChunksAreLoadedOrNot() {
        // Rivers 12 wide from west to east, every 64 blocks; the water lies two below the banks.
        PlannedPlacementTest.BlockAt land = (x, y, z) -> {
            boolean river = Math.floorMod(z, 64) < 12;
            return y > 64 || river && y > 62 ? Blocks.AIR.getDefaultState() : river && y > 50 ? Blocks.WATER.getDefaultState() : Blocks.STONE.getDefaultState();
        };
        StructureType type = start(spec().chance(1).spacing(0)).get(BRIDGE);
        List<String> previewed = explored(type, land, false);
        assertTrue(previewed.stream().anyMatch(o -> o.contains("approved")), previewed.toString());
        assertEquals(new java.util.TreeSet<>(previewed), new java.util.TreeSet<>(explored(type, land, true)), "the same bridges when the land is there already");
        // Water in the free space above the deck closes the way over the bridge.
        PlannedPlacementTest.BlockAt flood = (x, y, z) -> Math.floorMod(z, 64) == 6 && y > 62 && y <= 66 ? Blocks.WATER.getDefaultState() : land.at(x, y, z);
        List<String> closed = explored(type, flood, false);
        assertFalse(closed.stream().anyMatch(o -> o.contains("approved")), closed.toString());
        assertTrue(closed.stream().anyMatch(o -> o.contains("blocked at")), closed.toString());
        assertEquals(new java.util.TreeSet<>(closed), new java.util.TreeSet<>(explored(type, flood, true)));
    }

    /** What becomes of every bridge candidate of 12 by 12 chunks. */
    private static List<String> explored(StructureType type, PlannedPlacementTest.BlockAt land, boolean loaded) {
        PlacementLedger all = new PlannedPlacementTest().ledger();
        GenerationStats stats = new GenerationStats();
        CandidatePlanner planner = new CandidatePlanner(stats, new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        List<String> made = new ArrayList<>();
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                PlannedPlacementTest.World world = new PlannedPlacementTest.World();
                world.blocks = land;
                world.allLoaded = loaded ? 64 : null;
                for (CandidatePlanner.Outcome o : planner.decideIn(world.terrain(), all, x, z, Collections.singletonList(type))) {
                    Placement p = o.placement;
                    made.add(p == null ? x + " " + z + " " + o.reason + " " + o.detail
                            : x + " " + z + " approved " + middles(p) + " at " + p.anchorX() + " " + p.anchorY() + " " + p.anchorZ() + " " + p.libraryRotation());
                }
            }
        }
        assertEquals(0L, stats.rejections(RejectionReason.INVALID));
        return made;
    }

    @Test
    void theDeckLiesOnTheHigherSideAndTheEndsAreFilledBelow() {
        StructureType type = start(spec()).get(BRIDGE);
        IntBinaryOperator up = (i, row) -> row >= 6 && row < 18 ? LOW : row < 6 ? DECK : DECK + 2;
        Placement p = over(type, up);
        assertEquals(DECK + 1, p.anchorY());
        assertEquals(0, count(p.foundation()), "the layer below the deck reaches the ground");
        assertEquals(DECK + 1, over(type, (i, row) -> row >= 6 && row < 18 ? LOW : row < 6 ? DECK + 2 : DECK).anchorY());
        refused(null, type, (i, row) -> row >= 6 && row < 18 ? LOW : row < 6 ? DECK : DECK + 3);
        Placement high = over(start(spec().maxGroundVariation(3)).get(BRIDGE), (i, row) -> row >= 6 && row < 18 ? LOW : row < 6 ? DECK : DECK + 3);
        assertEquals(DECK + 2, high.anchorY());
        assertEquals(5 * 6, count(high.foundation()), "one layer below the first end, none below the middles and the second end");
        assertTrue(high.foundation().contains(0, DECK + 1, 5));
        refused("the ground under its first end is at y 64 to 67", type, (i, row) -> row >= 6 && row < 18 ? LOW : row == 0 && i == 0 ? DECK + 3 : DECK);
        // Measured from the deck, the gap is deep enough.
        assertEquals(3, middles(over(type, (i, row) -> row >= 6 && row < 18 ? DECK - 2 : row < 6 ? DECK : DECK + 2)));
        // A far side too low for the next length is not taken; the one behind it is.
        assertEquals(5, middles(over(type, (i, row) -> row >= 6 && row < 18 ? LOW : row >= 18 && row < 25 ? DECK - 3 : DECK)));
    }

    private static int count(VolumeSet volume) {
        long all = 0;
        for (Box b : volume.boxes()) {
            all += (long) b.sizeX() * b.sizeY() * b.sizeZ();
        }
        return (int) all;
    }

    @Test
    void threeBlocksOverTheDeckAreFreeAndStayFreeAndTheGapIsNotKept() {
        StructureType type = start(spec()).get(BRIDGE);
        for (int above = 1; above <= 4; above++) {
            CandidatePlannerTest.FakeTerrain land = gap(type, Rotation.NONE, 0, 0, 12);
            land.ground.put(CandidatePlannerTest.FakeTerrain.key(2, 14), DECK + above);
            for (int y = LOW + 1; y < DECK + above; y++) {
                land.voids.add("2," + y + ",14");
            }
            if (above < 4) {
                refused(RejectionReason.TERRAIN, "is blocked at 2 " + (DECK + above) + " 14", land, type);
            } else {
                assertEquals(3, middles(ask(land, type).placement), "a rock higher up stays");
            }
        }
        Placement p = over(type, (i, row) -> row >= 6 && row < 18 ? LOW : DECK);
        for (int row : new int[] {0, 6, 17, 24}) {
            assertTrue(p.everything().contains(2, DECK, row));
            assertTrue(p.everything().contains(2, DECK + 3, row), "row " + row);
        }
        assertFalse(p.everything().contains(2, DECK + 4, 9));
        // The middle is two blocks high, its lower one below the deck.
        assertTrue(p.everything().contains(2, DECK - 1, 9));
        assertFalse(p.everything().contains(2, DECK - 2, 9));
    }

    @Test
    void aClearSpaceOfAMiddleOpensTheWayOverIt() {
        files.put("test:middle", 5, 5, 4, "{\"format\": 1, \"ground_level\": 1, \"clear\": [[[0,2,0],[4,4,3]]]}", "0,2,0 air");
        StructureType type = start(StructureTypeSpec.builder().bridge(END, MIDDLE, FAR, 20)).get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(3, middles(over(type, (i, row) -> row >= 6 && row < 18 ? LOW + (row == 15 ? DECK + 3 - LOW : 0) : DECK)));
    }

    @Test
    void theBiomeIsAskedOnBothSidesAndNotBetween() {
        StructureType type = start(spec().denyBiomes(new ResourceLocation("minecraft:river"))).get(BRIDGE);
        ResourceLocation river = new ResourceLocation("minecraft:river");
        for (int row = 0; row < 25; row++) {
            CandidatePlannerTest.FakeTerrain land = gap(type, Rotation.NONE, 0, 0, 12);
            land.biomes.put(CandidatePlannerTest.FakeTerrain.key(4, row), river);
            assertEquals(row < 6 || row >= 18 ? RejectionReason.BIOME : null, ask(land, type).reason, "row " + row);
        }
    }

    @Test
    void anEndIsBuiltOverAFewColumnsThatLostTheirGround() {
        files.put("test:end", 12, 4, 6, LEVEL).put("test:middle", 12, 2, 4, LAMP).put("test:far", 12, 5, 7, LEVEL);
        StructureType type = start(spec()).get(BRIDGE);
        PlacementLedger own = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome made = planner().evaluateTest(gap(type, Rotation.NONE, 8, 0, 12), own, type, 8, 0, Rotation.NONE);
        assertNotNull(made.placement, made.reason + " " + made.detail);
        for (int lost : new int[] {64, 65}) {
            for (int low : new int[] {LOW, DECK - 3}) {
                CandidatePlannerTest.FakeTerrain hole = land(type, Rotation.NONE, 8, 0,
                        (i, row) -> row >= 6 && row < 18 ? LOW : row * 12 + i < lost ? low : DECK);
                assertEquals(lost > 64 ? "ground changed" : null, check(hole, own, made.placement, type, made.template), lost + " columns at " + low);
            }
            CandidatePlannerTest.FakeTerrain wood = gap(type, Rotation.NONE, 8, 0, 12);
            for (int i = 0; i < lost; i++) {
                wood.ground.put(CandidatePlannerTest.FakeTerrain.key(8 + i % 12, i / 12), DECK - 4);
                wood.trunks.put(CandidatePlannerTest.FakeTerrain.key(8 + i % 12, i / 12), DECK);
            }
            assertNull(check(wood, own, made.placement, type, made.template), lost + " trunks");
        }
    }

    @Test
    void aPartAsksItsEndsAndTheWayOverTheDeckAndNotTheGap() {
        StructureType type = start(spec()).get(BRIDGE);
        PlacementLedger own = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome made = planner().evaluateTest(gap(type, Rotation.NONE, 0, 0, 12), own, type, 0, 0, Rotation.NONE);
        Placement p = made.placement;
        assertNull(check(gap(type, Rotation.NONE, 0, 0, 12), own, p, type, made.template));
        assertNull(check(land(type, Rotation.NONE, 0, 0, (i, row) -> row >= 6 && row < 18 ? DECK : DECK), own, p, type, made.template), "the gap was filled");
        assertEquals("ground changed", check(land(type, Rotation.NONE, 0, 0, (i, row) -> row == 9 ? DECK + 1 : row >= 6 && row < 18 ? LOW : DECK), own, p, type, made.template));
        assertEquals("ground changed", check(land(type, Rotation.NONE, 0, 0, (i, row) -> row == 20 ? DECK + 1 : row >= 6 && row < 18 ? LOW : DECK), own, p, type, made.template));
        assertNull(check(land(type, Rotation.NONE, 0, 0, (i, row) -> row == 2 ? DECK - 3 : row >= 6 && row < 18 ? LOW : DECK), own, p, type, made.template), "a hole under an end");
        for (int deep = 3; deep <= 6; deep++) {
            for (int wood = DECK - deep; wood <= DECK + 1; wood++) {
                CandidatePlannerTest.FakeTerrain tree = gap(type, Rotation.NONE, 0, 0, 12);
                tree.ground.put(CandidatePlannerTest.FakeTerrain.key(3, 2), DECK - deep);
                tree.trunks.put(CandidatePlannerTest.FakeTerrain.key(3, 2), wood);
                assertNull(check(tree, own, p, type, made.template),
                        "a trunk under an end, " + deep + " deep, up to " + wood);
            }
        }
        for (int row : new int[] {2, 20}) {
            CandidatePlannerTest.FakeTerrain rock = gap(type, Rotation.NONE, 0, 0, 12);
            rock.stones.add("3," + (DECK + 1) + "," + row);
            rock.stones.add("3," + (DECK + 2) + "," + row);
            assertNull(check(rock, own, p, type, made.template), "a boulder on an end");
            rock.ground.put(CandidatePlannerTest.FakeTerrain.key(3, row), DECK - 3);
            assertNull(check(rock, own, p, type, made.template), "a boulder over ground that is too low");
            rock.stones.add("3," + DECK + "," + row);
            assertNull(check(rock, own, p, type, made.template), "a boulder that hides the hole under it");
            rock.stones.add("3," + (DECK - 1) + "," + row);
            rock.stones.add("3," + (DECK - 2) + "," + row);
            assertNull(check(rock, own, p, type, made.template), "a boulder that rests on the ground of the hole");
        }
        CandidatePlannerTest.FakeTerrain way = gap(type, Rotation.NONE, 0, 0, 12);
        way.stones.add("3," + (DECK + 1) + ",9");
        assertEquals("ground changed", check(way, own, p, type, made.template), "a boulder on the way over the gap");
        CandidatePlannerTest.FakeTerrain wet = gap(type, Rotation.NONE, 0, 0, 12);
        wet.liquid.add(CandidatePlannerTest.FakeTerrain.key(3, 24));
        assertEquals("ground changed", check(wet, own, p, type, made.template));
        assertTrue(p.parts().stream().map(part -> PartBuilder.check(wet, own, p, part, type, made.template, part.area()).detail)
                .anyMatch(d -> d != null && d.contains("under an end is topped by a liquid")));
        CandidatePlannerTest.FakeTerrain flood = gap(type, Rotation.NONE, 0, 0, 12);
        flood.liquid.add(CandidatePlannerTest.FakeTerrain.key(3, 10));
        assertNull(check(flood, own, p, type, made.template), "water in the gap");
    }

    private static String check(CandidatePlannerTest.FakeTerrain now, PlacementLedger own, Placement p, StructureType type, Template template) {
        for (Part part : p.parts()) {
            PartBuilder.Check check = PartBuilder.check(now, own, p, part, type, template, part.area());
            if (check.reason != null) {
                return check.reason;
            }
        }
        return null;
    }

    @Test
    void aBridgeIsAllowedInTheEndAndNotInTheNether() {
        StructureType type = start(spec().allowDimensionTypes("the_end", "the_nether")).get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        CandidatePlannerTest.FakeTerrain land = gap(type, Rotation.NONE, 2000, 0, 12);
        land.dimensionType = "the_end";
        land.dimension = 1;
        land.sky = false;
        CandidatePlanner.Outcome end = planner().evaluateTest(land, LedgerTestAccess.ledgerForRequests(1), type, 2000, 0, Rotation.NONE);
        assertNotNull(end.placement, end.reason + " " + end.detail);
        // Land with nothing below it: four blocks under the lowest layer of an end carry it, three do not.
        for (int bottom : new int[] {DECK - 5, DECK - 4}) {
            for (int x = 2000; x < 2005; x++) {
                for (int z = 0; z < 25; z++) {
                    for (int y = 0; y < (z == 20 && x == 2002 ? bottom : DECK - 5); y++) {
                        land.voids.add(x + "," + y + "," + z);
                    }
                }
            }
            CandidatePlanner.Outcome rim = planner().evaluateTest(land, LedgerTestAccess.ledgerForRequests(1), type, 2000, 0, Rotation.NONE);
            assertEquals(bottom == DECK - 5 ? null : RejectionReason.TERRAIN, rim.reason, rim.detail);
            assertTrue(rim.reason == null || rim.detail.contains("2002 20 is less than 4 blocks thick"), rim.detail);
        }
        land.dimensionType = "the_nether";
        land.dimension = -1;
        assertEquals(RejectionReason.DIMENSION, planner().evaluateTest(land, LedgerTestAccess.ledgerForRequests(-1), type, 2000, 0, Rotation.NONE).reason);
    }

    @Test
    void theSizeForARequestIsThatOfTheBridgeThatIsBuilt() {
        // Every middle writes 60,000 blocks, so ten are too many and nine are not.
        files.put("test:end", 100, 2, 6, LEVEL.split(", .clear")[0] + "}").put("test:middle", 100, 60, 10, LEVEL.split(", .clear")[0] + "}");
        StructureType type = start(StructureTypeSpec.builder().bridge(END, MIDDLE, END, 11).bridgeLength(128)).get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(11, type.bridge().mostMiddles());
        assertNull(type.tooBigForRequest(), "its shortest bridge is not");
        PlacementLedger own = LedgerTestAccess.ledgerForRequests(0);
        CandidatePlanner.Outcome ten = planner().evaluateRequest(gap(type, Rotation.NONE, 0, 0, 100), CandidatePlannerTest.LAND, own, type, 0, 0, Rotation.NONE, "a");
        assertEquals(RejectionReason.TOO_BIG, ten.reason, ten.detail);
        assertTrue(own.all().isEmpty());
        Placement nine = planner().evaluateRequest(gap(type, Rotation.NONE, 0, 0, 90), CandidatePlannerTest.LAND, own, type, 0, 0, Rotation.NONE, "a").placement;
        assertEquals(9, middles(nine));
    }

    @Test
    void anotherModLearnsTheMarkersOfEachPieceAndTheLargestSize() {
        DefinitionRegistry registry = start(spec());
        RequestService service = new RequestService(registry, planner(), new ServerRunRules(null, null, null), new GenerationStats(), null);
        assertEquals("[test:end, test:middle, test:far]", service.templateMarkers(BRIDGE).keySet().toString());
        MarkerPosition lamp = service.templateMarkers(BRIDGE).get(MIDDLE).get(0);
        assertEquals("lamp at 4 1 1 facing east", lamp.toString());
        assertEquals(MIDDLE, lamp.piece());
        assertEquals(0, lamp.copy());
        assertEquals(61, service.typeStatus(BRIDGE).largestSize());
        // In a built bridge each marker keeps the name its author gave it.
        StructureType type = registry.get(BRIDGE);
        PlacementLedger own = LedgerTestAccess.ledgerForRequests(0);
        Placement p = planner().evaluateRequest(gap(type, Rotation.NONE, 0, 0, 12), CandidatePlannerTest.LAND, own, type, 0, 0, Rotation.NONE, "a").placement;
        own.setState(p, PlacementState.COMPLETED, "");
        List<String> named = new ArrayList<>();
        for (MarkerPosition marker : RequestService.answer(p).markers()) {
            named.add(marker.name() + " " + marker.piece() + " " + marker.copy());
        }
        assertTrue(named.contains("lamp " + MIDDLE + " 1") && named.stream().noneMatch(n -> n.split(" ")[0].contains("/")), named.toString());
        assertNull(service.typeStatus(BRIDGE).tooBigForRequest());
    }
}
