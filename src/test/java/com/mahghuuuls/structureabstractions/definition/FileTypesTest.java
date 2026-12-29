package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.BiomeCheck;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.Builder;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.LimitScope;

import net.minecraft.block.BlockStone;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;

/** Structure types that a text file in the pack template folder registers. */
class FileTypesTest {

    private static final ResourceLocation TOWER = new ResourceLocation("pack:tower");
    private static final String PLAIN = "\"format\": 1, \"packTemplate\": \"pack:tower\"";

    @TempDir
    Path whole;
    /** The template folder. */
    private Path dir;
    private final BlockFiles game = new BlockFiles();
    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @BeforeEach
    void aTower() throws IOException {
        dir = whole.resolve("templates");
        building("pack:tower");
    }

    /** Puts a building of 5 by 6 by 5 with a front into the folder. */
    private void building(String id) throws IOException {
        ResourceLocation name = new ResourceLocation(id);
        game.put(id, 5, 6, 5, "{\"format\": 2, \"ground_level\": 1, \"front\": \"north\"}");
        for (String ending : new String[] {TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR}) {
            Path file = file(name.getNamespace() + "/" + name.getPath() + ending);
            try (InputStream in = game.open(name, ending); OutputStream out = Files.newOutputStream(file)) {
                byte[] some = new byte[4096];
                for (int n = in.read(some); n >= 0; n = in.read(some)) {
                    out.write(some, 0, n);
                }
            }
        }
    }

    private Path file(String name) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        return file;
    }

    private Path put(String name, String text) throws IOException {
        return Files.write(file(name), text.getBytes(StandardCharsets.UTF_8));
    }

    private PackTemplates packs() {
        return new PackTemplates(dir.toFile());
    }

    /** Starts the library with the files as they are, after a mod registered these types. */
    private DefinitionRegistry start(Consumer<DefinitionRegistry> mod) {
        infos.clear();
        warnings.clear();
        errors.clear();
        DefinitionRegistry registry = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
                infos.add(message);
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message) {
                errors.add(message);
            }
        });
        mod.accept(registry);
        registry.closeAndLoad(game, game, packs());
        return registry;
    }

    private DefinitionRegistry start() {
        return start(r -> { });
    }

    private StructureFileReader.Result read(String json) throws IOException {
        put("pack/tower.structure.json", json);
        return StructureFileReader.read(TOWER, packs(), game);
    }

    /** Asserts that the file has one problem, which has all of these texts. */
    private void refused(String json, String... texts) throws IOException {
        List<String> problems = read(json).problems;
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(Arrays.stream(texts).allMatch(problems.get(0)::contains), Arrays.toString(texts) + " not in " + problems);
    }

    /** Every value of the settings, by the name of its field. */
    private static Map<String, String> values(StructureTypeSpec spec) {
        Map<String, String> values = new TreeMap<>();
        try {
            for (Field field : StructureTypeSpec.class.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    Object value = field.get(spec);
                    values.put(field.getName(), value instanceof RoomSet ? rooms((RoomSet) value) : String.valueOf(value));
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return values;
    }

    private static String rooms(RoomSet set) {
        StringBuilder all = new StringBuilder(set.start() + " " + set.leastRooms() + " " + set.mostRooms() + " " + set.width() + " " + set.height());
        set.rooms().forEach(room -> all.append("; ").append(room.file()).append(' ').append(room.weight()).append(' ').append(room.least()).append(' ').append(room.most()));
        return all.toString();
    }

    // The table of settings.

    /** Each setting as a file writes it, and the same in code. */
    private static Map<String, Consumer<Builder>> settings() {
        Map<String, Consumer<Builder>> all = new LinkedHashMap<>();
        all.put("\"template\": \"mod:a\"", b -> b.template(new ResourceLocation("mod:a")));
        all.put("\"template\": [\"mod:a\", \"mod:b/c\"]", b -> b.template(new ResourceLocation("mod:a")).template(new ResourceLocation("mod:b/c")));
        all.put("\"packTemplate\": [\"pack:a\", \"pack:b\"]", b -> b.packTemplate(new ResourceLocation("pack:a")).packTemplate(new ResourceLocation("pack:b")));
        all.put("\"allowDimensions\": [0, -1]", b -> b.allowDimensions(0, -1));
        all.put("\"denyDimensions\": [7]", b -> b.denyDimensions(7));
        all.put("\"allowDimensionTypes\": [\"overworld\", \"the_end\"]", b -> b.allowDimensionTypes("overworld", "the_end"));
        all.put("\"denyDimensionTypes\": [\"the_nether\"]", b -> b.denyDimensionTypes("the_nether"));
        all.put("\"allowBiomes\": [\"minecraft:plains\", \"minecraft:desert\"]",
                b -> b.allowBiomes(new ResourceLocation("plains"), new ResourceLocation("desert")));
        all.put("\"denyBiomes\": [\"minecraft:ocean\"]", b -> b.denyBiomes(new ResourceLocation("ocean")));
        all.put("\"allowBiomeTypes\": [\"FOREST\"]", b -> b.allowBiomeTypes("FOREST"));
        all.put("\"denyBiomeTypes\": [\"HOT\", \"DRY\"]", b -> b.denyBiomeTypes("HOT", "DRY"));
        all.put("\"biomeCheck\": \"anchor\"", b -> b.biomeCheck(BiomeCheck.ANCHOR));
        all.put("\"chance\": 0.02", b -> b.chance(0.02));
        all.put("\"onlyOnRequest\": true", Builder::onlyOnRequest);
        all.put("\"spacing\": 200", b -> b.spacing(200));
        all.put("\"spacingGroup\": \"pack:towers\"", b -> b.spacingGroup("pack:towers"));
        all.put("\"shareColumnsWith\": [\"pack:caves\"]", b -> b.shareColumnsWith("pack:caves"));
        all.put("\"rotations\": [90]", b -> b.rotations(Rotation.CLOCKWISE_90));
        all.put("\"rotations\": [0, 180, 270]", b -> b.rotations(Rotation.NONE, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90));
        all.put("\"occurrenceLimit\": {\"limit\": 3, \"scope\": \"dimension\"}", b -> b.occurrenceLimit(3, LimitScope.DIMENSION));
        all.put("\"maxGroundVariation\": 7", b -> b.maxGroundVariation(7));
        all.put("\"foundationDepth\": 9", b -> b.foundationDepth(9));
        all.put("\"groundHeights\": [60, 90]", b -> b.groundHeights(60, 90));
        all.put("\"softSlope\": true", Builder::softSlope);
        all.put("\"hillsideExcavation\": true", b -> b.hillsideExcavation(true));
        all.put("\"allowWater\": true", b -> b.allowWater(true));
        all.put("\"underground\": [20, 50]", b -> b.underground(20, 50));
        all.put("\"undergroundShell\": 3", b -> b.undergroundShell(3));
        all.put("\"undergroundCover\": 8", b -> b.undergroundCover(8));
        all.put("\"cavePath\": true", Builder::cavePath);
        all.put("\"cavePath\": 20", b -> b.cavePath(20));
        all.put("\"surfacePath\": true", Builder::surfacePath);
        all.put("\"surfacePath\": 40", b -> b.surfacePath(40));
        all.put("\"waySize\": [2, 4]", b -> b.waySize(2, 4));
        all.put("\"wayLining\": {\"name\": \"minecraft:stonebrick\"}", b -> b.wayLining(Blocks.STONEBRICK.getDefaultState()));
        all.put("\"caveFloor\": [10, 60]", b -> b.caveFloor(10, 60));
        all.put("\"ceiling\": [30, 100]", b -> b.ceiling(30, 100));
        all.put("\"ceilingFreeDistance\": 9", b -> b.ceilingFreeDistance(9));
        all.put("\"sky\": [140, 200]", b -> b.sky(140, 200));
        all.put("\"skyFreeDistance\": 50", b -> b.skyFreeDistance(50));
        all.put("\"island\": true", Builder::island);
        all.put("\"islandFill\": {\"name\": \"minecraft:stone\", \"properties\": {\"variant\": \"granite\"}}",
                b -> b.islandFill(Blocks.STONE.getDefaultState().withProperty(BlockStone.VARIANT, BlockStone.EnumType.GRANITE)));
        all.put("\"ship\": true", Builder::ship);
        all.put("\"coast\": true", Builder::coast);
        all.put("\"waterDepth\": [3, 40]", b -> b.waterDepth(3, 40));
        all.put("\"mountainSide\": true", Builder::mountainSide);
        all.put("\"bridge\": {\"first\": {\"packTemplate\": \"pack:a\"}, \"middle\": {\"template\": \"mod:m\"}, \"second\": {\"packTemplate\": \"pack:b\"}, \"most\": 6}",
                b -> b.bridge(PieceFile.pack(new ResourceLocation("pack:a")), PieceFile.jar(new ResourceLocation("mod:m")), PieceFile.pack(new ResourceLocation("pack:b")), 6));
        all.put("\"bridgeLength\": 90", b -> b.bridgeLength(90));
        all.put("\"randomRooms\": {\"start\": {\"template\": \"mod:s\"}, \"room\": [{\"packTemplate\": \"pack:a\"}]}",
                b -> b.randomRooms(RoomSet.builder(new ResourceLocation("mod:s")).room(PieceFile.pack(new ResourceLocation("pack:a")), 1, 0, RoomSet.NO_LIMIT).build()));
        all.put("\"randomRooms\": {\"start\": {\"packTemplate\": \"pack:s\"}, \"room\": [{\"template\": \"mod:a\", \"weight\": 4}, {\"packTemplate\": \"pack:b\", \"least\": 1, \"most\": 3}],"
                + " \"rooms\": [5, 12], \"size\": [70, 24]}", b -> b.randomRooms(RoomSet.builder(PieceFile.pack(new ResourceLocation("pack:s")))
                .room(new ResourceLocation("mod:a"), 4, 0, RoomSet.NO_LIMIT).room(PieceFile.pack(new ResourceLocation("pack:b")), 1, 1, 3).rooms(5, 12).size(70, 24).build()));
        return all;
    }

    @Test
    void everySettingOfAFileIsTheSettingOfThatNameInCode() throws IOException {
        Map<String, String> untouched = values(StructureTypeSpec.builder().build());
        Set<String> tried = new TreeSet<>();
        for (Map.Entry<String, Consumer<Builder>> setting : settings().entrySet()) {
            StructureFileReader.Result file = read("{\"format\": 1, " + setting.getKey() + "}");
            assertEquals(Collections.<String>emptyList(), file.problems, setting.getKey());
            Builder code = StructureTypeSpec.builder();
            setting.getValue().accept(code);
            assertEquals(values(code.build()), values(file.spec), setting.getKey());
            String name = setting.getKey().split("\"")[1];
            tried.add(name);
            assertTrue(!values(file.spec).equals(untouched), "the example changes something: " + setting.getKey());
        }
        Set<String> rows = new TreeSet<>();
        SettingTable.rows().forEach(row -> rows.add(row.name));
        assertEquals(rows, tried, "every row has an example here");
    }

    @Test
    void everyMethodOfTheBuilderHasARow() {
        // Code; and in the settings file of the template.
        Set<String> without = new TreeSet<>(Arrays.asList("onMarker", "creatures"));
        Set<String> methods = methods(Builder.class);
        assertTrue(methods.containsAll(without), "a name that no method has any more");
        // A second method of the same name is a second way to say it, which needs a form of its own in the row.
        Map<String, Integer> ways = new TreeMap<>();
        for (Method method : Builder.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !without.contains(method.getName())) {
                ways.merge(method.getName(), 1, Integer::sum);
            }
        }
        ways.values().removeIf(n -> n == 1);
        assertEquals("{bridge=2, cavePath=2, surfacePath=2}", ways.toString());
        methods.removeAll(without);
        Set<String> rows = new TreeSet<>();
        SettingTable.rows().forEach(row -> rows.add(row.name));
        assertEquals(methods, rows);
    }

    private static Set<String> methods(Class<?> builder) {
        Set<String> methods = new TreeSet<>();
        for (Method method : builder.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !method.getName().equals("build")) {
                methods.add(method.getName());
            }
        }
        return methods;
    }

    @Test
    void everyMethodOfTheRoomBuilderHasAPartOfThatName() throws IOException {
        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("room", "[{\"packTemplate\": \"pack:a\"}]");
        parts.put("rooms", "[2, 3]");
        parts.put("size", "[40, 20]");
        assertEquals(parts.keySet(), methods(RoomSet.Builder.class));
        StringBuilder all = new StringBuilder();
        parts.forEach((name, value) -> all.append(", \"").append(name).append("\": ").append(value));
        assertEquals(Collections.<String>emptyList(), read("{\"format\": 1, \"randomRooms\": {\"start\": {\"packTemplate\": \"pack:s\"}" + all + "}}").problems);
    }

    @Test
    void aWrongPartOfABridgeOrOfRandomRoomsIsNamed() throws IOException {
        String ends = "\"first\": {\"packTemplate\": \"pack:a\"}, \"second\": {\"packTemplate\": \"pack:b\"}, \"most\": 3";
        refused("{\"format\": 1, \"bridge\": {" + ends + "}}", "\"bridge\" must be an object such as", "its part \"middle\" is missing");
        refused("{\"format\": 1, \"bridge\": {" + ends + ", \"middle\": \"pack:m\"}}", "\"bridge\" must be", "its part \"middle\" must be an object such as", "it is \"pack:m\"");
        refused("{\"format\": 1, \"bridge\": {" + ends + ", \"middle\": {}}}", "its part \"middle\" needs either \"template\", from a mod, or \"packTemplate\"");
        refused("{\"format\": 1, \"bridge\": {" + ends + ", \"middle\": {\"template\": \"mod:m\", \"packTemplate\": \"pack:m\"}}}", "needs either");
        refused("{\"format\": 1, \"bridge\": {" + ends + ", \"middle\": {\"packTemplate\": \"Middle\"}}}", "its part \"middle\" names \"Middle\"", "in small letters");
        refused("{\"format\": 1, \"bridge\": {" + ends + ", \"middle\": {\"packTemplate\": \"pack:m\"}, \"longest\": 3}}", "it has no part \"longest\"");
        refused("{\"format\": 1, \"bridge\": {" + ends.replace("3", "\"six\"") + ", \"middle\": {\"packTemplate\": \"pack:m\"}}}", "its part \"most\" must be a whole number, it is \"six\"");
        String start = "\"start\": {\"packTemplate\": \"pack:s\"}";
        refused("{\"format\": 1, \"randomRooms\": {" + start + "}}", "\"randomRooms\" must be an object such as", "its part \"room\" must be a list of rooms");
        refused("{\"format\": 1, \"randomRooms\": {\"room\": []}}", "its part \"start\" is missing");
        refused("{\"format\": 1, \"randomRooms\": {" + start + ", \"room\": [{\"weight\": 1}]}}", "room 1: it needs either");
        refused("{\"format\": 1, \"randomRooms\": {" + start + ", \"room\": [{\"packTemplate\": \"pack:a\", \"weight\": 0.5}]}}", "its part \"weight\" must be a whole number, it is 0.5");
        refused("{\"format\": 1, \"randomRooms\": {" + start + ", \"room\": [{\"packTemplate\": \"pack:a\"}], \"rooms\": 5}}", "its part \"rooms\" must be a list of two whole numbers");
        refused("{\"format\": 1, \"randomRooms\": {" + start + ", \"room\": [{\"packTemplate\": \"pack:a\"}], \"size\": [5]}}", "its part \"size\" must be a list of two");
        refused("{\"format\": 1, \"randomRooms\": {" + start + ", \"room\": [{\"packTemplate\": \"pack:a\"}, \"pack:b\"]}}", "room 2: it must be an object such as", "it is \"pack:b\"");
    }

    @Test
    void everyWrongPartOfABridgeOrOfRandomRoomsIsNamed() throws IOException {
        assertEquals(Arrays.asList("room 1: it has no part \"wieght\"", "room 2: it names \"Pack:x\"", "room 3: its part \"least\" must be a whole number", "its part \"rooms\" must be"),
                named(read("{\"format\": 1, \"randomRooms\": {\"start\": {\"packTemplate\": \"pack:s\"}, \"room\": [{\"packTemplate\": \"pack:a\", \"wieght\": 2},"
                        + " {\"packTemplate\": \"Pack:x\"}, {\"packTemplate\": \"pack:b\", \"least\": \"a\"}], \"rooms\": 7}}").problems,
                        "it has no part \"wieght\"", "it names \"Pack:x\"", "its part \"least\" must be a whole number", "its part \"rooms\" must be"));
        assertEquals(4, read("{\"format\": 1, \"bridge\": {\"first\": {\"packTemplat\": \"pack:a\"}, \"middle\": 5, \"most\": \"six\"}}").problems.size());
    }

    /** For each text the problem that has it, cut to where it stands and what comes before it in the last sentence. */
    private static List<String> named(List<String> problems, String... texts) {
        assertEquals(texts.length, problems.size(), problems.toString());
        List<String> found = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            int at = problems.get(i).indexOf(texts[i]);
            assertTrue(at >= 0, problems.get(i));
            String before = problems.get(i).substring(0, at);
            found.add((before.matches("(?s).*room \\d: ") ? before.substring(before.length() - "room 1: ".length()) : "") + texts[i]);
        }
        return found;
    }

    @Test
    void onlyUndergroundStandsBesideRandomRooms() throws IOException {
        String rooms = "\"randomRooms\": {\"start\": {\"packTemplate\": \"pack:s\"}, \"room\": [{\"packTemplate\": \"pack:a\"}]}";
        StructureTypeSpec one = read("{\"format\": 1, " + rooms + ", \"underground\": [20, 50]}").spec;
        StructureTypeSpec other = read("{\"format\": 1, \"underground\": [20, 50], " + rooms + "}").spec;
        assertEquals(values(one), values(other), "the order of a file does not count");
        assertEquals(Collections.<String>emptyList(), read("{\"format\": 1, " + rooms + ", \"underground\": [20, 50]}").problems);
        refused("{\"format\": 1, " + rooms + ", \"sky\": [140, 200]}", "2 ways where the structure stands", "\"randomRooms\" and \"sky\"");
        refused("{\"format\": 1, \"caveFloor\": [20, 50], " + rooms + ", \"underground\": [20, 50]}", "2 ways where the structure stands");
        refused("{\"format\": 1, \"ship\": true, \"bridge\": {\"first\": {\"packTemplate\": \"pack:a\"}, \"middle\": {\"packTemplate\": \"pack:a\"}, \"second\": {\"packTemplate\": \"pack:a\"},"
                + " \"most\": 3}}", "2 ways where the structure stands", "\"ship\" and \"bridge\"");
    }

    @Test
    void falseIsTheSameAsLeavingASwitchOut() throws IOException {
        Map<String, String> untouched = values(StructureTypeSpec.builder().build());
        for (String name : new String[] {"onlyOnRequest", "softSlope", "island", "ship", "coast", "mountainSide", "cavePath", "surfacePath"}) {
            StructureFileReader.Result file = read("{\"format\": 1, \"" + name + "\": false}");
            assertEquals(Collections.<String>emptyList(), file.problems, name);
            assertEquals(untouched, values(file.spec), name);
        }
        assertEquals(Collections.<String>emptyList(), read("{\"format\": 1, \"ship\": false, \"coast\": true}").problems);
    }

    @Test
    void aValueOfAnotherFormIsNamedWithWhatIsAllowed() throws IOException {
        refused("{\"format\": 1, \"chance\": \"often\"}", "\"chance\" must be a number", "it is \"often\"");
        refused("{\"format\": 1, \"spacing\": 1.5}", "\"spacing\" must be a whole number", "it is 1.5");
        refused("{\"format\": 1, \"spacing\": 1e999999999}", "\"spacing\" must be a whole number");
        refused("{\"format\": 1, \"spacing\": null}", "\"spacing\" must be a whole number", "it is null");
        refused("{\"format\": 1, \"sky\": 140}", "\"sky\" must be a list of two whole numbers", "it is 140");
        refused("{\"format\": 1, \"sky\": [140]}", "\"sky\" must be", "it is [140]");
        refused("{\"format\": 1, \"ship\": \"yes\"}", "\"ship\" must be true, or left out");
        refused("{\"format\": 1, \"allowWater\": 1}", "\"allowWater\" must be true or false");
        refused("{\"format\": 1, \"rotations\": [0, 45]}", "\"rotations\" must be a list of turns in degrees", "45 is not 0, 90, 180 or 270");
        refused("{\"format\": 1, \"allowBiomes\": \"minecraft:plains\"}", "\"allowBiomes\" must be a list of biome names");
        refused("{\"format\": 1, \"allowBiomes\": [\"minecraft:plains\", \"Desert\"]}", "\"Desert\" is not a name such as");
        refused("{\"format\": 1, \"packTemplate\": \"tower\"}", "\"packTemplate\" must be the name of a template in this folder", "it is \"tower\"");
        refused("{\"format\": 1, \"biomeCheck\": \"middle\"}", "\"biomeCheck\" must be", "\"anchor\"", "\"footprint\"");
        refused("{\"format\": 1, \"occurrenceLimit\": 1}", "\"occurrenceLimit\" must be an object such as");
        refused("{\"format\": 1, \"occurrenceLimit\": {\"limit\": 1, \"scope\": \"world\"}}", "with the scope \"save\" or \"dimension\"");
        refused("{\"format\": 1, \"occurrenceLimit\": {\"limit\": 1, \"scop\": \"save\"}}", "it has no part \"scop\"");
        refused("{\"format\": 1, \"islandFill\": {\"name\": \"other:marble\"}}", "\"islandFill\" must be a block", "no block has the name \"other:marble\"");
        refused("{\"format\": 1, \"islandFill\": {\"name\": \"minecraft:planks\", \"properties\": {\"variant\": \"pine\"}}}", "its property variant has no value \"pine\"",
                "it can be acacia, birch, dark_oak, jungle, oak, spruce");
        refused("{\"format\": 1, \"islandFill\": {\"name\": \"minecraft:planks\", \"properties\": {\"wood\": \"oak\"}}}", "it has no property \"wood\"; it has variant");
        refused("{\"format\": 1, \"islandFill\": {\"name\": \"minecraft:glass\", \"properties\": {\"wood\": \"oak\"}}}", "it has none");
        refused("{\"format\": 1, \"spacingGroup\": \"a\\nb\"}", "\"spacingGroup\" must be a text", "\"a\\nb\" has a line break");
        refused("{\"format\": 1, \"packTemplate\": \"a:tower\"}", "\"a:tower\" has one letter before the colon");
        refused("{\"format\": 1, \"islandFill\": \"minecraft:stone\"}", "\"islandFill\" must be a block such as");
        refused("{\"format\": 1, \"ship\": true, \"sky\": [140, 200]}", "2 ways where the structure stands", "\"ship\" and \"sky\"");
    }

    @Test
    void aSettingThatDoesNotExistIsNamedWithTheOneThatWasMeant() throws IOException {
        refused("{\"format\": 1, \"chnace\": 0.1}", "there is no setting \"chnace\"", "did you mean \"chance\"?");
        refused("{\"format\": 1, \"packtemplate\": \"pack:tower\"}", "did you mean \"packTemplate\"?");
        refused("{\"format\": 1, \"onMarker\": {}}", "there is no setting \"onMarker\"", "the settings are template, packTemplate, ");
        String far = read("{\"format\": 1, \"" + String.join("", Collections.nCopies(500, "x\\n")) + "\": 1}").problems.get(0);
        assertFalse(far.contains("\n"), "a name from a file cannot begin a new line in the log");
        assertTrue(far.length() < 1200, far);
    }

    // The file as a whole.

    @Test
    void aFileThatIsNotJsonNamesThePlace() throws IOException {
        refused("{\n  \"format\": 1,\n  \"chance\": 0.1,\n}", "this is not JSON", "line 4");
        refused("{\n  \"format\": 1\n  \"chance\": 0.1\n}", "this is not JSON", "line 3");
        refused("{\"format\": 1, chance: 0.1}", "this is not JSON", "line 1");
        refused("{\"format\": 1, 'chance': 0.1}", "this is not JSON");
        refused("{\"format\": 1, \"chance\": 0.1", "ends too early", "line 1");
        refused("{\"format\": 1} // the end", "text after the end", "line 1");
        refused("{\"format\": 1}\n{}", "text after the end", "line 2");
        refused("{\n\"format\": 1, \"spacingGroup\": \"C:\\user\"}", "a \\ before a letter that has no meaning there, line 2", "write \\\\ for a single");
        refused("{\n\"format\": 1, \"spacingGroup\": \"C:\\path\"}", "a \\ before a letter that has no meaning there, line 2", "write \\\\ for a single");
        refused("{\"format\": 1, \"spacingGroup\": \"C:\\temp\"}", "\"spacingGroup\" must be a text", "a tab", "write \\\\ for a single");
        refused("{\"format\": 1, \"spacingGroup\": \"\"}", "\"spacingGroup\" must be a text in quotation marks; a text in quotation marks is empty");
        refused("[1]", "must be one object");
        refused("", "the file is empty");
        refused(" \n\t ", "the file is empty");
        refused("\ufeff", "the file is empty");
        refused("{\"format\": 1, \"chance\": 0.1, \"spacing\": 3, \"chance\": 0.2}", "\"chance\" stands twice", "line 1");
        assertEquals(Collections.<String>emptyList(), read("\ufeff{\"format\": 1, \"chance\": 0.1}").problems, "Windows writes this mark at the start");
    }

    @Test
    void aFileThatWouldTakeTooMuchIsRefused() throws IOException {
        String many = String.join("", Collections.nCopies(100_000, "["));
        refused(many, "more than 64 levels", "line 1");
        refused("{\"format\": 1, \"sky\": " + many, "more than 64 levels");
        refused("{\"format\": 1, \"a\": \"" + String.join("", Collections.nCopies(StrictJson.MOST_BYTES, "x")) + "\"}", "larger than 1 MiB");
        String fits = "{\"format\": 1}";
        assertEquals(Collections.<String>emptyList(), read(fits + String.join("", Collections.nCopies(StrictJson.MOST_BYTES - fits.length(), " "))).problems);
        Files.write(file("pack/tower.structure.json"), "{\"format\": 1}".getBytes(Charset.forName("UTF-16")));
        List<String> problems = StructureFileReader.read(TOWER, packs(), game).problems;
        assertTrue(problems.get(0).contains("not saved as UTF-8"), problems.toString());
    }

    @Test
    void aFileOfAnotherFormatOrKindIsNotJudged() throws IOException {
        refused("{\"format\": 2, \"areas\": [], \"chance\": 7}", "format 2 was written for a newer version", "use a newer version of the library");
        refused("{\"format\": 1, \"kind\": \"area\", \"areas\": []}", "\"kind\" is \"area\"", "newer version of the library");
        refused("{\"chance\": 0.1}", "it needs \"format\": 1");
        refused("{\"format\": \"1\"}", "it needs \"format\": 1");
        refused("{\"format\": 0}", "it needs \"format\": 1");
        assertEquals(Collections.<String>emptyList(), read("{\"format\": 1, \"kind\": \"structure\", \"chance\": 0.1}").problems);
        put("pack/tower.structure.json", "{\"format\": 2, \"chance\": 7}");
        start();
        assertEquals(1, warnings.size(), "a file for a newer library gives this one line: " + warnings);
    }

    @Test
    void aDamagedFileNeverDoesMoreThanGiveProblems() throws IOException {
        String good = "{\n  " + PLAIN + ",\n  " + String.join(",\n  ", "\"allowBiomes\": [\"minecraft:plains\"]", "\"chance\": 0.02", "\"rotations\": [0, 90]",
                "\"occurrenceLimit\": {\"limit\": 3, \"scope\": \"save\"}", "\"wayLining\": {\"name\": \"minecraft:stone\", \"properties\": {\"variant\": \"granite\"}}") + "\n}";
        assertEquals(Collections.<String>emptyList(), read(good).problems);
        for (int end = 0; end < good.length(); end++) {
            assertFalse(read(good.substring(0, end)).problems.isEmpty(), "cut after " + end);
        }
        Random random = new Random(5);
        byte[] bytes = good.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 2000; i++) {
            byte[] wrong = bytes.clone();
            wrong[random.nextInt(wrong.length)] = (byte) random.nextInt(256);
            Files.write(file("pack/tower.structure.json"), wrong);
            for (String problem : StructureFileReader.read(TOWER, packs(), game).problems) {
                assertFalse(problem.contains("Exception") || problem.contains("cannot be read:"), problem);
                assertTrue(problem.matches("(?s).*(line \\d|\"|UTF-8).*"), "it names a place: " + problem);
            }
        }
    }

    // Types from files in the registry.

    @Test
    void aFileRegistersTheTypeOfItsFolderAndName() throws IOException {
        put("pack/tower.structure.json", "{" + PLAIN + ", \"allowBiomes\": [\"minecraft:plains\"], \"chance\": 0.02}");
        building("pack:ruins/small");
        put("pack/ruins/small.structure.json", "{\"format\": 1, \"packTemplate\": \"pack:ruins/small\", \"onlyOnRequest\": true}");
        DefinitionRegistry registry = start();
        assertEquals(Collections.<String>emptyList(), warnings);
        assertEquals(2, registry.types().size());
        assertTrue(registry.get(TOWER).enabled());
        assertEquals(0.02, registry.get(TOWER).spec().chance());
        assertEquals(TOWER, registry.get(TOWER).templates().get(0).id());
        assertTrue(registry.get(new ResourceLocation("pack:ruins/small")).enabled());
    }

    @Test
    void everyKindOfPlaceIsTheSameTypeFromAFileAndFromCode() throws IOException {
        Map<String, Consumer<Builder>> kinds = new LinkedHashMap<>();
        kinds.put("", b -> { });
        settings().forEach((json, code) -> {
            String name = json.split("\"")[1];
            // Those two name buildings of their own.
            if (SettingTable.row(name).place && !name.equals("bridge") && !name.equals("randomRooms")) {
                kinds.put(", " + json, code);
            }
        });
        assertEquals(9, kinds.size());
        for (Map.Entry<String, Consumer<Builder>> kind : kinds.entrySet()) {
            put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.5" + kind.getKey() + "}");
            StructureType file = start().get(TOWER);
            assertEquals(Collections.<String>emptyList(), warnings, kind.getKey());
            Files.delete(dir.resolve("pack/tower.structure.json"));
            Builder code = StructureTypeSpec.builder().packTemplate(TOWER).chance(0.5);
            kind.getValue().accept(code);
            StructureType mod = start(r -> r.register(TOWER, code.build())).get(TOWER);
            assertTrue(mod.enabled() && file.enabled(), kind.getKey());
            assertEquals(values(mod.spec()), values(file.spec()), kind.getKey());
            assertEquals(mod.templates().get(0).identity(), file.templates().get(0).identity());
            assertEquals(mod.sources().keySet(), file.sources().keySet());
            assertEquals(mod.rotations(), file.rotations());
        }
    }

    @Test
    void allMistakesOfAFileAreNamedTogetherEachInALineOfItsOwn() throws IOException {
        Path file = put("pack/tower.structure.json", "{" + PLAIN + ", \"skyy\": [140, 200], \"chance\": 7, \"spacng\": 40}");
        DefinitionRegistry registry = start();
        assertFalse(registry.get(TOWER).enabled());
        assertEquals(3, warnings.size(), warnings.toString());
        for (String text : new String[] {"there is no setting \"skyy\"; did you mean \"sky\"?", "there is no setting \"spacng\"; did you mean \"spacing\"?",
                "chance 7.0 is outside 0 to 1"}) {
            assertEquals(1, warnings.stream().filter(w -> w.contains(text) && w.contains(file.toAbsolutePath().toString())).count(), text + " in " + warnings);
        }
        put("pack/tower.structure.json", "{" + PLAIN + ", \"packTemplate\": \"pack:other\", \"spacing\": -4}");
        start();
        assertEquals(2, warnings.size(), warnings.toString());
        put("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": \"pack:missing\", \"spacing\": \"far\"}");
        start();
        assertTrue(warnings.size() == 2 && warnings.get(1).contains("missing.nbt"), "a building that is not there is named with the rest: " + warnings);
    }

    @Test
    void aProblemNamesTheSettingAsTheFileWritesIt() throws IOException {
        String[][] wrong = {{"spacing", "-1"}, {"occurrenceLimit", "{\"limit\": -1, \"scope\": \"save\"}"}, {"maxGroundVariation", "-2"}, {"foundationDepth", "-1"},
                {"rotations", "[]"}, {"groundHeights", "[90, 60]"}, {"underground", "[50, 20]"}, {"underground", "[1, 20]"}, {"undergroundShell", "-1", "underground"},
                {"undergroundCover", "-1", "underground"}, {"cavePath", "3", "underground"}, {"surfacePath", "65", "underground"},
                {"waySize", "[0, 9]", "underground"}, {"wayLining", "{\"name\": \"minecraft:torch\"}", "underground"}, {"wayLining", "{\"name\": \"minecraft:sand\"}", "underground"},
                {"caveFloor", "[60, 10]"}, {"ceiling", "[60, 10]"}, {"ceilingFreeDistance", "0", "ceiling"}, {"sky", "[200, 140]"}, {"sky", "[140, 300]"}, {"skyFreeDistance", "0", "sky"},
                {"islandFill", "{\"name\": \"minecraft:torch\"}", "island"}, {"waterDepth", "[0, 9]", "island"}, {"waterDepth", "[9, 3]", "island"}, {"waterDepth", "[0, 9]", "ship"},
                {"chance", "7"}};
        Map<String, String> places = new TreeMap<>();
        places.put("underground", "[20, 50]");
        places.put("ceiling", "[20, 50]");
        places.put("sky", "[140, 200]");
        places.put("island", "true");
        places.put("ship", "true");
        for (String[] one : wrong) {
            String way = one[0].startsWith("way") ? ", \"cavePath\": true" : "";
            put("pack/tower.structure.json", "{" + PLAIN + ", \"" + one[0] + "\": " + one[1] + way + (one.length < 3 ? "" : ", \"" + one[2] + "\": " + places.get(one[2])) + "}");
            start();
            assertTrue(warnings.stream().anyMatch(w -> w.contains(": " + one[0] + " ")), Arrays.toString(one) + " in " + warnings);
        }
    }

    @Test
    void aWrongNameOfABuildingIsNotCalledAMissingOne() throws IOException {
        for (String wrong : new String[] {"\"packTemplate\": \"tower\"", "\"packTemplat\": \"pack:tower\"", "\"template\": 5"}) {
            put("pack/tower.structure.json", "{\"format\": 1, " + wrong + "}");
            start();
            assertEquals(1, warnings.size(), warnings.toString());
        }
        String rooms = "\"randomRooms\": {\"start\": {\"packTemplate\": \"pack:tower\"}, \"room\": [{\"packTemplate\": \"pack:tower\"}]}";
        for (String[] wrong : new String[][] {{"\"bridge\": 5", "\"bridge\" must be"}, {"\"randomRooms\": 5, \"underground\": [10, 50]", "\"randomRooms\" must be"},
                {rooms, "needs \"underground\" too"}, {rooms + ", \"underground\": 5", "\"underground\" must be"}}) {
            put("pack/tower.structure.json", "{\"format\": 1, " + wrong[0] + "}");
            start();
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains(wrong[1]), warnings.toString());
        }
        put("pack/tower.structure.json", "{\"format\": 1, \"spacng\": 5}");
        start();
        assertTrue(warnings.size() == 2 && warnings.get(1).contains("no template given"), warnings.toString());
    }

    @Test
    void aBuildingThatIsNamedOftenIsReadOnce() throws IOException {
        put("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": [" + String.join(", ", Collections.nCopies(30_000, "\"pack:tower\"")) + "], \"chance\": 0.5}");
        DefinitionRegistry registry = assertTimeoutPreemptively(Duration.ofSeconds(20), () -> start());
        List<Template> templates = registry.get(TOWER).templates();
        assertEquals(30_000, templates.size(), "it is chosen as often as it is named");
        assertTrue(templates.stream().allMatch(t -> t == templates.get(0)));
    }

    @Test
    void twoBuildingsThatAreNamedOftenAreReadOnce() throws IOException {
        building("pack:other");
        put("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": [" + String.join(",", Collections.nCopies(35_000, "\"pack:tower\"")) + ","
                + String.join(",", Collections.nCopies(35_000, "\"pack:other\"")) + "], \"chance\": 0.5}");
        DefinitionRegistry registry = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> start());
        assertEquals(70_000, registry.get(TOWER).templates().size());
        assertEquals(2, registry.get(TOWER).files().size());
    }

    @Test
    void aModAuthorGetsEveryProblem() throws IOException {
        StructureTypeSpec.Builder many = StructureTypeSpec.builder().chance(0.1);
        for (int i = 0; i < 60; i++) {
            many.packTemplate(new ResourceLocation("pack:gone" + i));
        }
        DefinitionRegistry registry = start(r -> r.register(TOWER, many.build()));
        assertEquals(60, registry.get(TOWER).disabledReasons().size());
        assertEquals(60, registry.validate(TOWER, null).problems.size());
    }

    @Test
    void aLengthForBridgesIsSaidToDoNothingElsewhere() throws IOException {
        put("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5, \"bridgeLength\": 40}");
        start();
        assertEquals(1, warnings.stream().filter(w -> w.contains("its bridgeLength has no effect")).count(), warnings.toString());
        put("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5}");
        start();
        assertTrue(warnings.stream().noneMatch(w -> w.contains("bridgeLength")), warnings.toString());
        String part = "{\"packTemplate\": \"pack:tower\"}";
        put("pack/tower.structure.json", "{\"format\": 1, \"chance\": 0.5, \"bridgeLength\": 40, \"bridge\": {\"first\": " + part + ", \"middle\": " + part + ", \"second\": " + part + ", \"most\": 4}}");
        assertTrue(start().get(TOWER).enabled(), warnings.toString());
        assertTrue(warnings.stream().noneMatch(w -> w.contains("has no effect")), warnings.toString());
    }

    @Test
    void aBuildingInBothPlacesIsNamedOnce() throws IOException {
        DefinitionRegistry registry = start(r -> r.register(TOWER, StructureTypeSpec.builder().chance(0.1).template(TOWER).packTemplate(TOWER).packTemplate(TOWER).build()));
        assertEquals(1, registry.get(TOWER).disabledReasons().stream().filter(l -> l.contains("both as a template in a jar")).count());
    }

    @Test
    void namesThatNothingHasGiveTwentyLines() throws IOException {
        StringBuilder names = new StringBuilder("\"minecraft:plains\"");
        for (int i = 0; i < 500; i++) {
            names.append(", \"missing:b").append(i).append('"');
        }
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.5, \"allowBiomes\": [" + names + "]}");
        assertTrue(start().get(TOWER).enabled());
        assertEquals(21, warnings.size());
        assertTrue(warnings.get(20).contains("480 more"), warnings.get(20));
    }

    @Test
    void aFileFullOfMistakesGivesTwentyLines() throws IOException {
        StringBuilder all = new StringBuilder("{" + PLAIN);
        for (int i = 0; i < 40_000; i++) {
            all.append(", \"wrong").append(i).append("\": 1");
        }
        put("pack/tower.structure.json", all + "}");
        DefinitionRegistry registry = start();
        assertEquals("more than 20 problems", registry.files().get(0).count());
        assertEquals("more than 20 problems", registry.checkFiles(null, null).get(0).count());
        assertEquals(21, warnings.size());
        assertTrue(warnings.get(20).contains("there are more problems"));
        assertEquals(21, registry.get(TOWER).disabledReasons().size());
        assertEquals(21, registry.validate(TOWER, null).problems.size());
        put("pack/tower.structure.json", "{" + PLAIN + String.join("", Collections.nCopies(20_000, ", \"spacing\": 1")) + "}");
        assertEquals(21, registry.validate(TOWER, null).problems.size());
    }

    @Test
    void aWrongFileDoesNotTouchTheOthers() throws IOException {
        for (int i = 0; i < 10; i++) {
            put("pack/tower" + i + ".structure.json", i == 4 ? "{\"format\": 1," : "{" + PLAIN + ", \"chance\": 0.1}");
        }
        DefinitionRegistry registry = start();
        assertEquals(10, registry.types().size());
        assertEquals(9, registry.types().stream().filter(StructureType::enabled).count());
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("tower4.structure.json"));
    }

    @Test
    void theTypeOfAModWinsOverAFileWithItsId() throws IOException {
        Path file = put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.5}");
        DefinitionRegistry registry = start(r -> r.register(TOWER, StructureTypeSpec.builder().packTemplate(TOWER).chance(0.1).build()));
        assertEquals(0.1, registry.get(TOWER).spec().chance());
        assertTrue(registry.get(TOWER).enabled());
        assertEquals(1, registry.types().size());
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("is refused") && warnings.get(0).contains(file.toAbsolutePath().toString()) && warnings.get(0).contains("pack:tower"));
        assertEquals(0.1, registry.get(TOWER).spec().chance());
        assertEquals(Collections.<String>emptyList(), registry.validate(TOWER, null).problems, "validate looks at the type of the mod");
    }

    @Test
    void aBiomeThatIsNotThereIsOnlyAWarning() throws IOException {
        game.missingBiome = new ResourceLocation("minecraft:plans");
        put("pack/tower.structure.json", "{" + PLAIN + ", \"allowBiomes\": [\"minecraft:plans\"], \"chance\": 0.1}");
        assertTrue(start().get(TOWER).enabled());
        assertTrue(warnings.size() == 1 && warnings.get(0).contains("minecraft:plans"), warnings.toString());
    }

    @Test
    void validateReadsTheFileAsItIsNow() throws IOException {
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 7}");
        DefinitionRegistry registry = start();
        assertEquals(Collections.singletonList("chance 7.0 is outside 0 to 1"), registry.validate(TOWER, null).problems);
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.7}");
        assertEquals(Collections.<String>emptyList(), registry.validate(TOWER, null).problems);
        assertFalse(registry.get(TOWER).enabled(), "the registered type stays as it was loaded");
        put("pack/tower.structure.json", "{");
        assertTrue(registry.validate(TOWER, null).problems.get(0).contains("ends too early"));
        Files.delete(dir.resolve("pack/tower.structure.json"));
        assertEquals(Collections.singletonList("the file cannot be opened"), registry.validate(TOWER, null).problems);
    }

    @Test
    void aNameThatIsNotAllowedIsRefusedAndNotReadAsAnother() throws IOException {
        for (String name : new String[] {"pack/Tower.structure.json", "Pack2/tower.structure.json", "pack/my tower.structure.json", "tower.structure.json",
                "pack/big.structure.json.txt", "pack/small.Structure.json", "p/tower.structure.json"}) {
            Path file = put(name, "{" + PLAIN + ", \"chance\": 0.5}");
            DefinitionRegistry registry = start();
            assertEquals(0, registry.types().size(), name);
            assertEquals(1, warnings.size(), name + " " + warnings);
            assertTrue(warnings.get(0).startsWith(file.toAbsolutePath().toString()), warnings.get(0));
            Files.delete(file);
        }
        put("pack/notes.json", "{");
        put("pack/tower.structure.json.bak", "{");
        start();
        assertEquals(Collections.<String>emptyList(), warnings, "other files are not looked at");
    }

    @Test
    void aLinkThatLeadsOutOfTheFolderIsNotFollowed() throws Exception {
        Path elsewhere = Files.createDirectories(whole.resolve("elsewhere"));
        Files.write(elsewhere.resolve("far.structure.json"), ("{" + PLAIN + ", \"chance\": 0.5}").getBytes(StandardCharsets.UTF_8));
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.5}");
        Path link = dir.resolve("pack/out");
        Path loop = dir.resolve("pack/loop");
        linkFolder(link, elsewhere);
        linkFolder(loop, dir);
        try {
            assertTrue(Files.isRegularFile(link.resolve("far.structure.json")), "the link works");
            DefinitionRegistry registry = start();
            assertEquals(1, registry.types().size());
            assertTrue(registry.get(TOWER).enabled());
            assertEquals(2, warnings.size(), warnings.toString());
            assertTrue(warnings.stream().allMatch(w -> w.contains("is a link to another folder")), warnings.toString());
            // The check of a file, reached through the folder: not every user of Windows may make a link to a file.
            IOException outside = assertThrows(IOException.class, () -> packs().open(new ResourceLocation("pack:out/far"), StructureFileReader.ENDING));
            assertTrue(outside.getMessage().contains("leads out of the template folder"), outside.getMessage());
        } finally {
            Files.delete(link);
            Files.delete(loop);
        }
    }

    @Test
    void aLinkToAFileOutsideIsNotRead() throws IOException {
        Path elsewhere = Files.createDirectories(whole.resolve("elsewhere"));
        Files.write(elsewhere.resolve("far.structure.json"), ("{" + PLAIN + ", \"chance\": 0.5}").getBytes(StandardCharsets.UTF_8));
        Path file = dir.resolve("pack/far.structure.json");
        try {
            Files.createSymbolicLink(file, elsewhere.resolve("far.structure.json"));
        } catch (IOException | UnsupportedOperationException e) {
            Assumptions.assumeTrue(false, "Windows allows a link to a file only for some users: " + e);
        }
        assertFalse(start().get(new ResourceLocation("pack:far")).enabled());
        assertTrue(warnings.get(0).contains("leads out of the template folder"), warnings.toString());
    }

    /** A link to a folder: a symbolic link, or a junction where Windows does not allow one. */
    private static void linkFolder(Path link, Path target) throws IOException, InterruptedException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException e) {
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).start().waitFor(), "no link made: " + e);
        }
    }

    @Test
    void typesFromFilesComeAfterThoseOfModsInAFixedOrder() throws IOException {
        for (String name : new String[] {"b", "a_b", "a/c", "a-b", "a"}) {
            put("pack/" + name + ".structure.json", "{" + PLAIN + ", \"chance\": 0.5}");
        }
        List<String> order = new ArrayList<>();
        start(r -> r.register(new ResourceLocation("zoo:mod"), StructureTypeSpec.builder().packTemplate(TOWER).build())).types().forEach(t -> order.add(t.id().toString()));
        assertEquals(Arrays.asList("zoo:mod", "pack:a-b", "pack:a", "pack:a/c", "pack:a_b", "pack:b"), order);
        assertNotEquals(0, infos.size());
    }

    // What the command shows.

    @Test
    void aFileThatWasCorrectedIsRightInACheckAndStaysOffUntilTheNextStart() throws IOException {
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 7}");
        put("pack/other.structure.json", "{" + PLAIN + ", \"chance\": 0.5}");
        put("Pack.structure.json", "{");
        DefinitionRegistry registry = start(r -> r.register(new ResourceLocation("mod:own"), StructureTypeSpec.builder().packTemplate(TOWER).build()));
        put("mod/own.structure.json", "{");
        Assembly.Piece building = new Assembly.Piece(TOWER, Assembly.Source.PACK, 0, Collections.<String>emptyList());
        Template kept = registry.piece(building);
        building("pack:unnamed");
        Assembly.Piece unnamed = new Assembly.Piece(new ResourceLocation("pack:unnamed"), Assembly.Source.PACK, 0, Collections.<String>emptyList());
        Template keptUnnamed = registry.piece(unnamed);
        assertNotNull(keptUnnamed);
        assertEquals(Arrays.asList("Pack.structure.json 1", "pack/other.structure.json 0", "pack/tower.structure.json 1"), states(registry.files()));
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.7}");
        put("pack/late.structure.json", "{" + PLAIN + ", \"chance\": 7, \"spacing\": -1}");
        int said = warnings.size() + infos.size() + errors.size();
        for (String one : new String[] {"pack:tower", "pack/tower.structure.json"}) {
            assertEquals(Collections.singletonList("pack/tower.structure.json 0"), states(registry.checkFiles(one, null)));
        }
        assertEquals(Arrays.asList("Pack.structure.json 1", "mod/own.structure.json 1", "pack/late.structure.json 2", "pack/other.structure.json 0",
                "pack/tower.structure.json 0"), states(registry.checkFiles(null, null)));
        assertTrue(registry.checkFiles("mod:own", null).get(0).problems.get(0).contains("a mod registers a structure type with the same id"));
        assertEquals(Collections.<String>emptyList(), states(registry.checkFiles("pack:nothing", null)));
        assertEquals(said, warnings.size() + infos.size() + errors.size(), "a check says nothing in the log");
        assertEquals(3, registry.types().size());
        assertSame(kept, registry.piece(building), "the running game keeps its buildings");
        assertSame(keptUnnamed, registry.piece(unnamed), "also those that only a placement names");
        assertTrue(registry.files().get(1).isCalled("pack:other") && registry.files().get(1).isCalled("pack/other.structure.json") && !registry.files().get(1).isCalled("pack:tower"));
        assertFalse(registry.get(TOWER).enabled());
        assertEquals("pack/tower.structure.json 1", states(registry.files()).get(2), "the list shows the start");
        assertTrue(registry.isFromFile(TOWER) && !registry.isFromFile(new ResourceLocation("mod:own")));
        game.missingBiome = new ResourceLocation("minecraft:plans");
        put("pack/tower.structure.json", "{" + PLAIN + ", \"chance\": 0.5, \"allowBiomes\": [\"minecraft:plans\"]}");
        FileState noted = registry.checkFiles("pack:tower", null).get(0);
        assertTrue(noted.problems.isEmpty() && noted.notes.size() == 1 && noted.notes.get(0).contains("minecraft:plans"), noted.notes.toString());
    }

    private static List<String> states(List<FileState> files) {
        List<String> states = new ArrayList<>();
        files.forEach(file -> states.add(file.name + " " + file.problems.size()));
        return states;
    }
}
