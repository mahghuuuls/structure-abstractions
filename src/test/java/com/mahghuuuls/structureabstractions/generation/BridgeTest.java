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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.PieceFile;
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
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** A structure joined from several pieces: its blocks, markers, records and what a type of pieces refuses. */
class BridgeTest {

    private static final ResourceLocation BRIDGE = new ResourceLocation("test:bridge");
    private static final ResourceLocation END = new ResourceLocation("test:end");
    private static final ResourceLocation MIDDLE = new ResourceLocation("test:middle");
    private static final ResourceLocation FAR = new ResourceLocation("test:far");
    private static final String LAMP = "{\"format\": 1, \"ground_level\": 1, \"markers\": [{\"name\": \"lamp\", \"pos\": [4, 1, 1], \"facing\": \"east\"}]}";
    private static final String LEVEL = "{\"format\": 1, \"ground_level\": 1, \"clear\": [[[1,2,0],[3,3,2]]]}";

    private final BlockFiles files = new BlockFiles().put("test:end", 5, 4, 6, LEVEL).put("test:middle", 5, 2, 4, LAMP).put("test:far", 5, 5, 7, LEVEL);
    private final List<String> warnings = new ArrayList<>();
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
        assertEquals("its shortest bridge is 17 blocks long; the longest allowed is 16", refused(spec().bridgeLength(16)));
        assertEquals("longest bridge 129 is outside 1 to 128", refused(spec().bridgeLength(129)));
        assertEquals("a bridge of at most 0 middles is not possible; it needs 1 or more", refused(StructureTypeSpec.builder().bridge(END, MIDDLE, FAR, 0)));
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
        CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
        for (Rotation r : Rotation.values()) {
            int x = 200 * (int) nextId;
            CandidatePlanner.Outcome made = planner().evaluateTest(land, ledger, type.withMiddles(3), x, 8, r);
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
        return new CandidatePlanner(new GenerationStats(), null, null, null, null, null, null, null);
    }

    @Test
    void anUpdateThatChangesAPieceStopsAHalfBuiltBridgeAndNamesTheFile() {
        StructureType type = start(spec()).get(BRIDGE);
        Placement p = planner().evaluateTest(new CandidatePlannerTest.FakeTerrain(), ledger, type.withMiddles(3), 8, 8, Rotation.CLOCKWISE_90).placement;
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
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().bridge(PieceFile.jar(MIDDLE), PieceFile.pack(MIDDLE), PieceFile.jar(MIDDLE), 3)
                .onMarker("lamp", c -> { }).onMarker("banner", c -> { });
        DefinitionRegistry registry = start(spec, new PackTemplates(folder.toFile()));
        StructureType type = registry.get(BRIDGE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(4 + 3 * 2 + 4, type.bridge().longest().sizeZ());
        IBlockState planks = Blocks.PLANKS.getDefaultState();
        List<Integer> rows = new ArrayList<>();
        for (TemplateBlock b : type.bridge().longest().blocks()) {
            if (b.state() == planks) {
                rows.add(b.z());
            }
        }
        assertEquals(Arrays.asList(4, 6, 8), rows);
        Placement p = planner().evaluateTest(new CandidatePlannerTest.FakeTerrain(), ledger, type.withMiddles(2), 8, 8, Rotation.NONE).placement;
        Template again = new PlacedTemplates(start(spec, new PackTemplates(folder.toFile()))).same(p);
        assertNotNull(again);
        assertEquals(12, again.sizeZ());
        List<String> markers = new ArrayList<>();
        for (Marker m : MarkerHandoff.markersAt(again, p)) {
            markers.add(p.markerName(m.name()).name + p.markerName(m.name()).copy);
        }
        // The copy counts all pieces of that name, so name and copy together mean one piece.
        assertEquals(Arrays.asList("lamp0", "banner1", "banner2", "lamp3"), markers);
        assertNotEquals(type.bridge().first(), type.bridge().middle());
    }

    @Test
    void anotherModLearnsTheMarkersOfEachPieceAndTheLargestSize() {
        DefinitionRegistry registry = start(spec());
        RequestService service = new RequestService(registry, planner(), new GenerationStats(), null);
        assertEquals("[test:end, test:middle, test:far]", service.templateMarkers(BRIDGE).keySet().toString());
        MarkerPosition lamp = service.templateMarkers(BRIDGE).get(MIDDLE).get(0);
        assertEquals("lamp at 4 1 1 facing east", lamp.toString());
        assertEquals(MIDDLE, lamp.piece());
        assertEquals(0, lamp.copy());
        assertEquals(61, service.typeStatus(BRIDGE).largestSize());
        assertNull(service.typeStatus(BRIDGE).tooBigForRequest());
    }
}
