package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** Creature places: how files declare them, what is checked, and which contents belong to a place. */
class CreaturePlaceTest {

    private static final ResourceLocation TYPE = new ResourceLocation("test:crypt");
    private static final String ZOMBIE = "\"groups\": [{\"creatures\": [{\"id\": \"minecraft:zombie\"}]}]";

    private final BlockFiles files = new BlockFiles();
    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** A sidecar with one place at 2 1 2 and these more entries. */
    private static String place(String more) {
        return "{\"format\": 3, \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,2]" + (more.isEmpty() ? "" : ", " + more) + "}]}";
    }

    private static String one(String creature) {
        return place("\"groups\": [{\"creatures\": [" + creature + "]}]");
    }

    private static String quoted(String data) {
        return "\"" + data.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static Declarations read(String json) {
        List<String> problems = new ArrayList<>();
        Declarations d = SidecarReader.read(new StringReader(json), problems);
        assertEquals(new ArrayList<String>(), problems, json);
        return d;
    }

    private DefinitionRegistry registry(StructureTypeSpec spec) {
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
                warnings.add(message);
            }
        });
        registry.register(TYPE, spec);
        registry.closeAndLoad(files, files, new PackTemplates(new File("no-such-folder")));
        return registry;
    }

    /** The type of one room of 5 by 4 by 5 with this sidecar. */
    private StructureType crypt(String sidecar) {
        infos.clear();
        warnings.clear();
        files.put("test:crypt", 5, 4, 5, sidecar);
        return registry(StructureTypeSpec.builder().template(new ResourceLocation("test:crypt")).build()).get(TYPE);
    }

    /** Asserts that the type is off and that one WARN line has all of these texts. */
    private void refused(String sidecar, String... texts) {
        assertFalse(crypt(sidecar).enabled(), sidecar.substring(0, Math.min(300, sidecar.length())));
        assertTrue(warnings.stream().anyMatch(w -> Arrays.stream(texts).allMatch(w::contains)), Arrays.toString(texts) + " not in " + warnings);
    }

    private static CreatureContents.Place contents(StructureType type, String place) {
        return type.creatures().of(Assembly.PLAIN, new ResourceLocation("test:crypt"), place);
    }

    private static String nested(int levels) {
        StringBuilder text = new StringBuilder("{a:");
        for (int i = 2; i < levels; i++) {
            text.append('[');
        }
        text.append("[]");
        for (int i = 2; i < levels; i++) {
            text.append(']');
        }
        return text.append('}').toString();
    }

    // The settings file.

    @Test
    void aFileGivesEverySettingOfAPlaceAndTheWriterWritesItBack() {
        String json = "{\"format\": 3, \"creatures\": ["
                + "{\"name\": \"guard\", \"pos\": [2,1,3], \"facing\": \"east\", \"returns\": {\"total\": 20, \"most_alive\": 6, \"wait\": [5, 9]}, \"distance\": 24, \"spread\": 0,"
                + " \"groups\": [{\"weight\": 3, \"creatures\": [{\"id\": \"minecraft:skeleton\", \"count\": [2, 4], \"data\": \"{CustomName:\\\"Bob\\\"}\"},"
                + " {\"id\": \"gone:dragon\", \"optional\": true}]}, {\"creatures\": [{\"id\": \"witch\", \"count\": 2, \"extras\": false}]}]},"
                + "{\"name\": \"farm\", \"pos\": [0,0,0], \"returns\": {\"total\": \"no_end\"}, " + ZOMBIE + "},"
                + "{\"name\": \"in_code\", \"pos\": [1,1,1]}]}";
        Declarations d = read(json);
        assertEquals(3, d.creatures().size());
        CreaturePlace guard = d.creatures().get(0);
        assertEquals("guard 2 1 3 3", guard.name() + " " + guard.x() + " " + guard.y() + " " + guard.z() + " " + guard.facingIndex());
        CreatureSet set = guard.declared();
        assertEquals("true 20 6 5 9 24 0", set.returns() + " " + set.total() + " " + set.mostAlive() + " " + set.leastWait() + " " + set.mostWait() + " "
                + set.distance() + " " + set.spread());
        assertEquals(3, set.groups().get(0).weight());
        CreatureEntry skeleton = set.groups().get(0).creatures().get(0);
        assertEquals("minecraft:skeleton 2 4 {CustomName:\"Bob\"} false true", skeleton.id() + " " + skeleton.least() + " " + skeleton.most() + " " + skeleton.dataText()
                + " " + skeleton.isOptional() + " " + skeleton.hasExtras());
        assertTrue(set.groups().get(0).creatures().get(1).isOptional());
        assertEquals(1, set.groups().get(1).weight());
        CreatureEntry witch = set.groups().get(1).creatures().get(0);
        assertEquals("minecraft:witch 2 2 false", witch.id() + " " + witch.least() + " " + witch.most() + " " + witch.hasExtras());

        CreatureSet farm = d.creatures().get(1).declared();
        assertEquals("true " + CreatureSet.NO_END + " 4 10 40 32 2", farm.returns() + " " + farm.total() + " " + farm.mostAlive() + " " + farm.leastWait() + " "
                + farm.mostWait() + " " + farm.distance() + " " + farm.spread());
        assertEquals(2, d.creatures().get(1).facingIndex(), "north, as for a marker");
        assertNull(d.creatures().get(2).declared());

        String written = SidecarWriter.write(d);
        Declarations back = read(written);
        assertTrue(written.contains("\"format\": 3"), written);
        assertEquals(d.creatures().toString(), back.creatures().toString());
        assertEquals("{CustomName:\"Bob\"}", back.creatures().get(0).declared().groups().get(0).creatures().get(0).dataText());
        assertEquals(written, SidecarWriter.write(back));
        String bob = SidecarWriter.write(read(one("{\"id\": \"minecraft:zombie\", \"data\": \"{CustomName:Bob's}\"}")));
        assertTrue(bob.contains("{CustomName:Bob's}"), bob);
    }

    @Test
    void withoutReturnsThePlaceWorksOnce() {
        CreatureSet set = read(place(ZOMBIE)).creatures().get(0).declared();
        assertFalse(set.returns());
        assertEquals(CreatureSet.DEFAULT_DISTANCE, set.distance());
        assertEquals(CreatureSet.DEFAULT_SPREAD, set.spread());
    }

    @Test
    void mistakesInTheFormAreNamed() {
        String[][] all = {
            {"{\"format\": 4}", "newer version"},
            {"{\"format\": 2, \"creatures\": []}", "\"creatures\" needs \"format\": 3"},
            {"{\"creatures\": []}", "\"creatures\" needs \"format\": 3"},
            {"{\"format\": 3, \"creatures\": {}}", "\"creatures\" must be a list"},
            {"{\"format\": 3, \"creatures\": [7]}", "each creature place must be an object"},
            {"{\"format\": 3, \"creatures\": [{\"pos\": [0,0,0]}]}", "creature place needs a \"name\""},
            {"{\"format\": 3, \"creatures\": [{\"name\": \"The Boss\", \"pos\": [0,0,0]}]}", "creature place needs a \"name\""},
            {"{\"format\": 3, \"creatures\": [{\"name\": \"a\"}]}", "creature place a pos"},
            {place("\"facing\": \"up\""), "creature place guard has facing \"up\""},
            {place("\"colour\": 1"), "creature place guard has unknown key \"colour\""},
            {place("\"distance\": 20"), "creature place guard needs \"groups\""},
            {place("\"spread\": 1.5, " + ZOMBIE), "guard \"spread\" must be a whole number"},
            {place("\"returns\": 20, " + ZOMBIE), "guard \"returns\" must be an object"},
            {place("\"returns\": {}, " + ZOMBIE), "guard needs a \"total\""},
            {place("\"returns\": {\"total\": \"all\"}, " + ZOMBIE), "or \"no_end\""},
            {place("\"returns\": {\"total\": 5, \"most\": 1}, " + ZOMBIE), "unknown key \"most\""},
            {place("\"returns\": {\"total\": 5, \"wait\": [1,2,3]}, " + ZOMBIE), "\"wait\" must be a whole number, or a list of two"},
            {place("\"groups\": [[]]"), "guard: each group must be an object"},
            {place("\"groups\": [{\"wait\": 1, \"creatures\": []}]"), "guard group has unknown key \"wait\""},
            {one("\"minecraft:zombie\""), "guard: each creature must be an object"},
            {one("{\"count\": 1}"), "guard: a creature needs an \"id\""},
            {one("{\"id\": \"minecraft:zombie\", \"count\": \"two\"}"), "guard minecraft:zombie \"count\" must be"},
            {one("{\"id\": \"minecraft:zombie\", \"data\": {}}"), "guard minecraft:zombie \"data\" must be one text"},
            {one("{\"id\": \"minecraft:zombie\", \"optional\": \"yes\"}"), "guard minecraft:zombie \"optional\" must be true or false"},
            {one("{\"id\": \"minecraft:zombie\", \"nbt\": \"{}\"}"), "guard minecraft:zombie has unknown key \"nbt\""},
        };
        for (String[] c : all) {
            List<String> problems = new ArrayList<>();
            SidecarReader.read(new StringReader(c[0]), problems);
            assertTrue(problems.stream().anyMatch(p -> p.contains(c[1])), c[1] + " not in " + problems);
        }
    }

    @Test
    void filesOfEarlierVersionsKeepTheirFormatAndTheirText() throws IOException {
        int seen = 0;
        for (File file : new File("src/pilot/resources/assets/structureabstractionspilot/structures").listFiles((d, n) -> n.endsWith(".sa.json"))) {
            List<String> problems = new ArrayList<>();
            Declarations d = SidecarReader.read(new StringReader(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)), problems);
            assertTrue(problems.isEmpty() && d.creatures().isEmpty(), file + " " + problems);
            String written = SidecarWriter.write(d);
            assertTrue(written.contains(d.doors().isEmpty() && d.front() == Declarations.NO_FRONT ? "\"format\": 1" : "\"format\": 2"), written);
            assertFalse(written.contains("creatures"), written);
            assertEquals(written, SidecarWriter.write(read(written)));
            seen++;
        }
        assertTrue(seen >= 8, "" + seen);
    }

    // What the game must know.

    @Test
    void aSoundPlaceLeavesTheTypeOnAndIsFoundByItsName() {
        StructureType type = crypt(one("{\"id\": \"minecraft:zombie\", \"count\": [2, 3], \"data\": " + quoted("{CustomName:\"Bob\",Health:7f}") + "}"));
        assertTrue(type.enabled(), warnings.toString());
        assertEquals(Collections.singleton("guard"), type.creatures().names());
        CreatureContents.Place guard = contents(type, "guard");
        CreatureContents.Creature zombie = guard.groups().get(0).creatures().get(0);
        assertEquals("Bob", zombie.body().data().getString("CustomName"));
        assertEquals(7f, zombie.body().data().getFloat("Health"), "the author decides about health");
        zombie.body().data().setString("CustomName", "changed");
        assertEquals("Bob", zombie.body().data().getString("CustomName"));
        assertNull(contents(type, "boss"));
        assertEquals(new ArrayList<String>(), warnings);
    }

    @Test
    void aTypeWithoutPlacesHasNoContents() {
        StructureType type = crypt(null);
        assertTrue(type.enabled());
        assertTrue(type.creatures().names().isEmpty());
        assertNull(contents(type, "guard"));
        assertEquals(0, type.mostCreatures());
    }

    @Test
    void aPlaceWhoseCreaturesNobodyGivesTurnsTheTypeOff() {
        refused(place(""), "test:crypt", "creature place guard", "no creatures");
    }

    @Test
    void unknownAndUnfitIdsTurnTheTypeOffUnlessOptional() {
        refused(one("{\"id\": \"gone:dragon\"}"), "creature place guard", "gone:dragon", "not registered");
        refused(one("{\"id\": \"minecraft:armor_stand\"}"), "guard", "minecraft:armor_stand", "not a living creature");
        refused(one("{\"id\": \"minecraft:item_frame\", \"optional\": true}"), "guard", "minecraft:item_frame", "not a living creature");
        refused(one("{\"id\": \"minecraft:horse\", \"data\": " + quoted("{Passengers:[{id:\"gone:rider\"}]}") + "}"), "guard", "gone:rider", "not registered");

        StructureType type = crypt(place("\"groups\": [{\"creatures\": [{\"id\": \"gone:dragon\", \"optional\": true}, {\"id\": \"minecraft:zombie\"}]},"
                + "{\"creatures\": [{\"id\": \"gone:dragon\", \"optional\": true}]}]"));
        assertTrue(type.enabled(), warnings.toString());
        List<CreatureContents.Group> groups = contents(type, "guard").groups();
        assertEquals("true false", groups.get(0).creatures().get(0).missing() + " " + groups.get(0).creatures().get(1).missing(), "positions as the author wrote them");
        assertTrue(groups.get(0).usable());
        assertFalse(groups.get(1).usable());
        assertEquals(1, contents(type, "guard").mostLiving());
        assertEquals(2, infos.stream().filter(i -> i.contains("guard") && i.contains("gone:dragon") && i.contains("optional")).count(), infos.toString());
        assertEquals(new ArrayList<String>(), warnings);

        StructureType none = crypt(one("{\"id\": \"minecraft:horse\", \"optional\": true, \"data\": " + quoted("{Passengers:[{id:\"gone:rider\"}]}") + "}"));
        assertTrue(none.enabled(), warnings.toString());
        assertFalse(contents(none, "guard").groups().get(0).usable(), "a stack comes whole or not at all");
        assertEquals(0, none.mostCreatures());
    }

    @Test
    void theCheckOfASingleFileLooksAtItsCreatures() {
        files.put("test:crypt", 5, 4, 5, one("{\"id\": \"gone:dragon\"}"));
        ResourceLocation id = new ResourceLocation("test:crypt");
        DefinitionRegistry.TemplateCheck check = DefinitionRegistry.checkFile(id, files, files);
        assertNull(check.template);
        assertTrue(check.problems.get(0).contains("guard") && check.problems.get(0).contains("gone:dragon"), check.problems.toString());
        files.put("test:crypt", 5, 4, 5, place("\"groups\": [{\"creatures\": [{\"id\": \"minecraft:zombie\", \"data\": \"{Pos:[0d,0d,0d]}\"},"
                + " {\"id\": \"gone:dragon\", \"optional\": true}]}]"));
        check = DefinitionRegistry.checkFile(id, files, files);
        assertNotNull(check.template);
        assertEquals(2, check.notes.size(), check.notes.toString());
    }

    @Test
    void anUnfinishedBuildingWhoseFileNoTypeListsIsFinishedWithoutItsCreatures() {
        DefinitionRegistry registry = registry(StructureTypeSpec.builder().template(new ResourceLocation("test:gone")).build());
        files.put("test:old", 5, 4, 5, one("{\"id\": \"gone:dragon\"}"));
        Template old = registry.piece(new Assembly.Piece(new ResourceLocation("test:old"), Assembly.Source.JAR, 1, Collections.<String>emptyList()));
        assertNotNull(old, warnings.toString());
        assertEquals(1, old.declarations().creatures().size());
    }

    @Test
    void aFileThatOnlyNamesAPlaceIsSoundWithANote() {
        files.put("test:crypt", 5, 4, 5, place(""));
        DefinitionRegistry.TemplateCheck check = DefinitionRegistry.checkFile(new ResourceLocation("test:crypt"), files, files);
        assertNotNull(check.template);
        assertTrue(check.notes.size() == 1 && check.notes.get(0).contains("guard") && check.notes.get(0).contains("code"), check.notes.toString());
    }

    @Test
    void oneCheckNamesTheProblemsOfAllFilesAndThePlacesOfTheType() {
        files.put("test:one", 5, 4, 5, "{\"markers\": [{\"name\": \"loot\", \"pos\": [9,0,0]}]}");
        files.put("test:two", 5, 4, 5, one("{\"id\": \"gone:dragon\"}"));
        DefinitionRegistry registry = registry(StructureTypeSpec.builder().template(new ResourceLocation("test:one")).template(new ResourceLocation("test:two")).build());
        String problems = registry.validate(TYPE, null).problems.toString();
        assertTrue(problems.contains("marker loot") && problems.contains("gone:dragon"), problems);
        files.put("test:one", 5, 4, 5, null);
        files.put("test:two", 5, 4, 5, place(ZOMBIE));
        DefinitionRegistry.TypeCheck check = registry.validate(TYPE, null);
        assertEquals(new ArrayList<String>(), check.problems);
        assertEquals(Collections.singleton("guard"), check.creaturePlaces);
    }

    @Test
    void aFileThatATypeListsTwiceGivesItsLinesOnce() {
        ResourceLocation crypt = new ResourceLocation("test:crypt");
        files.put("test:crypt", 5, 4, 5, one("{\"id\": \"minecraft:zombie\", \"data\": \"{Pos:[1d,2d,3d]}\"}"));
        StructureType type = registry(StructureTypeSpec.builder().template(crypt).template(crypt).build()).get(TYPE);
        assertEquals(1, warnings.stream().filter(w -> w.contains("has Pos")).count(), warnings.toString());
        assertEquals(1, type.mostCreatures());
        files.put("test:crypt", 5, 4, 5, one("{\"id\": \"gone:dragon\"}"));
        assertEquals(1, registry(StructureTypeSpec.builder().template(crypt).template(crypt).build()).get(TYPE).disabledReasons().size());
    }

    @Test
    void settingsForReturningCreaturesAreRefusedWhereCreaturesComeOnce() {
        CreatureEntry zombie = CreatureEntry.of(new ResourceLocation("minecraft:zombie"));
        for (CreatureSet.Builder set : Arrays.asList(CreatureSet.once().mostAlive(9), CreatureSet.once().wait(1, 40), CreatureSet.once().wait(10, 41))) {
            List<String> problems = new ArrayList<>();
            assertNull(CreatureContents.check("place", set.group(1, zombie).build(), files, problems, l -> { }, l -> { }));
            assertTrue(problems.get(0).contains("place works once"), problems.toString());
        }
        List<String> problems = new ArrayList<>();
        assertNotNull(CreatureContents.check("place", CreatureSet.once().group(1, zombie).build(), files, problems, l -> { }, l -> { }));
        assertNotNull(CreatureContents.check("place", CreatureSet.returning(5).mostAlive(9).wait(1, 1_000_000).group(1_000_000, zombie).build(), files, problems, l -> { }, l -> { }));
        assertEquals(new ArrayList<String>(), problems);
    }

    @Test
    void valuesOutOfTheirRangeTurnTheTypeOff() {
        assertTrue(crypt(place("\"distance\": 1, \"spread\": 0, " + ZOMBIE)).enabled());
        assertTrue(crypt(place("\"distance\": 128, \"spread\": 16, " + ZOMBIE)).enabled());
        assertTrue(crypt(place("\"returns\": {\"total\": 1, \"most_alive\": 1, \"wait\": 1}, " + ZOMBIE)).enabled());
        refused(place("\"distance\": 0, " + ZOMBIE), "guard has distance 0");
        refused(place("\"distance\": 129, " + ZOMBIE), "guard has distance 129");
        refused(place("\"spread\": -1, " + ZOMBIE), "guard has spread -1");
        refused(place("\"spread\": 17, " + ZOMBIE), "guard has spread 17");
        refused(place("\"returns\": {\"total\": 0}, " + ZOMBIE), "guard has a total of 0");
        refused(place("\"returns\": {\"total\": 5, \"most_alive\": 0}, " + ZOMBIE), "guard allows 0");
        refused(place("\"returns\": {\"total\": 5, \"wait\": [0, 5]}, " + ZOMBIE), "guard has a wait of 0 to 5");
        refused(place("\"returns\": {\"total\": 5, \"wait\": [6, 5]}, " + ZOMBIE), "guard has a wait of 6 to 5");
        refused(place("\"returns\": {\"total\": 5, \"wait\": [1, 1000001]}, " + ZOMBIE), "guard has a wait of 1 to 1000001");
        refused(place("\"groups\": []"), "guard has no group");
        refused(place("\"groups\": [{\"weight\": 1000001, \"creatures\": [{\"id\": \"minecraft:zombie\"}]}]"), "guard has a group of weight 1000001");
        refused(place("\"groups\": [{\"creatures\": []}]"), "guard has a group without creatures");
        refused(place("\"groups\": [{\"weight\": 0, \"creatures\": [{\"id\": \"minecraft:zombie\"}]}]"), "guard has a group of weight 0");
        refused(one("{\"id\": \"minecraft:zombie\", \"count\": 0}"), "guard wants 0 to 0 of minecraft:zombie");
        refused(one("{\"id\": \"minecraft:zombie\", \"count\": [3, 2]}"), "guard wants 3 to 2 of minecraft:zombie");
    }

    @Test
    void aPlaceLiesInsideTheStructureSpaceOnce() {
        refused("{\"format\": 3, \"creatures\": [{\"name\": \"a\", \"pos\": [5,0,0], " + ZOMBIE + "}]}", "creature place a is outside the template at 5,0,0");
        refused("{\"format\": 3, \"structure_space\": [[[0,0,0],[4,2,4]]], \"creatures\": [{\"name\": \"a\", \"pos\": [0,3,0], " + ZOMBIE + "}]}",
                "creature place a is outside the structure space at 0,3,0");
        files.put("test:open", 2, 2, 1, "{\"format\": 3, \"creatures\": [{\"name\": \"a\", \"pos\": [0,1,0], " + ZOMBIE + "}]}", "0,1,0 air", "1,1,0 air");
        assertTrue(files.load("test:open").problems.toString().contains("creature place a is outside the structure space at 0,1,0"), "without a declared space the blocks are the space");
        refused("{\"format\": 3, \"creatures\": [{\"name\": \"a\", \"pos\": [0,0,0], " + ZOMBIE + "}, {\"name\": \"a\", \"pos\": [1,0,0], " + ZOMBIE + "}]}",
                "creature place a is declared more than once");
    }

    @Test
    void creaturesAreNoPartOfTheIdentityOfABuilding() {
        long plain = crypt(null).templates().get(0).identity();
        assertEquals(plain, crypt(place(ZOMBIE)).templates().get(0).identity());
        assertEquals(plain, crypt(one("{\"id\": \"minecraft:witch\", \"count\": 3}")).templates().get(0).identity());
        assertEquals(crypt(null).templates().get(0).extent(), crypt(place(ZOMBIE)).templates().get(0).extent());
    }

    @Test
    void changingOneDeclarationKeepsTheCreaturePlaces() {
        Declarations d = read("{\"format\": 3, \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,2], " + ZOMBIE + "}], \"markers\": [{\"name\": \"m\", \"pos\": [0,0,0]}],"
                + " \"clear\": [[[1,1,1],[3,2,3]]], \"access\": [{\"route\": [[0,1,0],[0,2,0]]}], \"doors\": [{\"name\": \"d\", \"cells\": [[2,1,0],[2,2,0]]}]}");
        Box box = Box.between(1, 1, 1, 1, 1, 1);
        Map<String, Declarations> changed = new LinkedHashMap<>();
        changed.put("withDoors", d.withDoors(new ArrayList<>()));
        changed.put("withDoor", d.withDoor(d.doors().get(0)));
        changed.put("withoutDoor", d.withoutDoor("d"));
        for (Declarations.Space space : Declarations.Space.values()) {
            changed.put("withSpace " + space, d.withSpace(space, box));
        }
        changed.put("withoutSpace", d.withoutSpace(Declarations.Space.CLEAR, 0));
        changed.put("withMarker", d.withMarker(new Marker("n", 1, 1, 1, 0)));
        changed.put("withoutMarker", d.withoutMarker("m"));
        changed.put("withAccess", d.withAccess(d.access().get(0)));
        changed.put("withoutAccess", d.withoutAccess(0));
        changed.put("withGroundLevel", d.withGroundLevel(1));
        changed.put("withFront", d.withFront(2));
        changed.forEach((what, now) -> assertEquals(d.creatures().toString(), now.creatures().toString(), what));
        assertTrue(new Declarations(0, VolumeSet.empty(), new ArrayList<>(), new ArrayList<>(),
                VolumeSet.empty(), VolumeSet.empty(),
                VolumeSet.empty()).creatures().isEmpty());
        assertEquals(new ArrayList<>(), d.withCreatures(new ArrayList<>()).creatures());
    }

    @Test
    void placesAreAddedReplacedAndRemovedByName() {
        Declarations d = read("{\"format\": 3, \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,2], " + ZOMBIE + "}, {\"name\": \"boss\", \"pos\": [1,1,1], " + ZOMBIE + "}]}");
        CreaturePlace guard = new CreaturePlace("guard", 3, 1, 3, 1, null);
        assertEquals("[guard 3, boss 1, last 0]", names(d.withCreature(guard).withCreature(new CreaturePlace("last", 0, 1, 0, 0, null))));
        assertEquals("[boss 1]", names(d.withoutCreature("guard")));
        assertNull(d.withoutCreature("nobody"));
        assertTrue(d.hasCreature("boss"));
        assertFalse(d.withoutCreature("boss").hasCreature("boss"));
        assertEquals("[guard 2, boss 1]", names(d), "the first ones stay as they are");
    }

    private static String names(Declarations d) {
        return d.creatures().stream().map(p -> p.name() + " " + p.x()).collect(java.util.stream.Collectors.toList()).toString();
    }

    @Test
    void aStructureWithAnOpenDoorKeepsItsCreaturePlaces() {
        StructureType type = crypt("{\"format\": 3, \"doors\": [{\"name\": \"d\", \"cells\": [[2,1,0],[2,2,0]]}], \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,2], "
                + ZOMBIE + "}]}");
        assertTrue(type.enabled(), warnings.toString());
        Template open = type.opened(type.templates().get(0), Collections.singletonList("d"));
        assertEquals(1, open.declarations().creatures().size());
        CreaturePlace guard = open.declarations().creatures().get(0);
        assertNotNull(type.creatures().of(open.assembly(), open.id(), guard.name()));
    }

    // The data of a creature.

    @Test
    void dataIsRefusedAboveItsLimitsAndTakenAtThem() {
        StringBuilder longest = new StringBuilder("{CustomName:\"");
        while (longest.length() < CreatureData.MAX_LENGTH - 2) {
            longest.append('a');
        }
        String atLimit = longest + "\"}";
        assertEquals(65_536, atLimit.length());
        assertTrue(crypt(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(atLimit) + "}")).enabled(), warnings.toString());
        refused(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(longest + "a\"}") + "}"), "guard minecraft:zombie", "65537 characters");

        assertTrue(crypt(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(nested(64)) + "}")).enabled(), warnings.toString());
        refused(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(nested(65)) + "}"), "guard minecraft:zombie", "more than 64 levels");
        refused(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(nested(30_000)) + "}"), "guard minecraft:zombie", "more than 64 levels");
        StringBuilder brackets = new StringBuilder("{CustomName:\"\\\"");
        for (int i = 0; i < 100; i++) {
            brackets.append('[');
        }
        assertTrue(crypt(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(brackets + "\"}") + "}")).enabled(), "brackets in a name are no levels: " + warnings);
    }

    @Test
    void dataThatCannotBeReadNamesPlaceAndCreature() {
        for (String wrong : new String[] {"{CustomName:\"Bob\"", "", "{", "[]", "{a:[1,\"b\"]}", "{a:1}}", "{Passengers:5}", "{Passengers:[\"zombie\"]}", "{Passengers:[{a:1}]}"}) {
            refused(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(wrong) + "}"), "creature place guard", "minecraft:zombie");
        }
    }

    @Test
    void whatBelongsToOneSingleCreatureIsLeftOutWithOneLine() {
        String data = "{id:\"minecraft:pig\",Pos:[1d,2d,3d],Motion:[0d,0d,0d],Rotation:[0f,0f],UUIDMost:1L,UUIDLeast:2L,Dimension:-1,CustomName:\"Bob\","
                + "Passengers:[{id:\"minecraft:skeleton\",Pos:[1d,2d,3d],CustomName:\"Up\",Passengers:[{id:\"minecraft:bat\",UUIDMost:5L,UUIDLeast:5L}]}]}";
        StructureType type = crypt(one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted(data) + "}"));
        assertTrue(type.enabled(), warnings.toString());
        CreatureBody zombie = contents(type, "guard").groups().get(0).creatures().get(0).body();
        assertEquals("minecraft:zombie", zombie.id().toString());
        assertEquals("Bob", zombie.data().getString("CustomName"));
        assertEquals(1, zombie.data().getSize());
        assertEquals(1, zombie.riders().size());
        CreatureBody skeleton = zombie.riders().get(0);
        assertEquals("Up", skeleton.data().getString("CustomName"));
        assertEquals(1, skeleton.data().getSize());
        assertEquals(1, skeleton.riders().size());
        assertTrue(skeleton.riders().get(0).data().isEmpty());
        assertEquals("[minecraft:zombie, minecraft:skeleton, minecraft:bat]", zombie.kinds().toString());
        assertEquals(1, warnings.size(), warnings.toString());
        for (String key : new String[] {"guard", "minecraft:zombie", "id", "Pos", "Motion", "Rotation", "UUIDMost", "UUIDLeast", "Dimension"}) {
            assertTrue(warnings.get(0).contains(key), key + " not in " + warnings);
        }
    }

    // Structures of several pieces, and turns.

    @Test
    void aViewTurnsPlacesWithTheBuilding() {
        files.put("test:crypt", 5, 4, 9, "{\"format\": 3, \"creatures\": [{\"name\": \"a\", \"pos\": [1,2,7], \"facing\": \"west\", " + ZOMBIE
                + "}], \"markers\": [{\"name\": \"a\", \"pos\": [1,2,7], \"facing\": \"west\"}]}");
        Template t = files.load("test:crypt").template;
        Set<String> seen = new HashSet<>();
        for (Rotation r : Rotation.values()) {
            CreaturePlace p = t.view(r).creatures().get(0);
            Marker m = t.view(r).markers().get(0);
            assertEquals(m.x() + " " + m.y() + " " + m.z() + " " + m.facingIndex(), p.x() + " " + p.y() + " " + p.z() + " " + p.facingIndex());
            seen.add(p.x() + " " + p.z() + " " + p.facingIndex());
        }
        assertEquals(4, seen.size());
    }

    @Test
    void everyCopyOfARoomHasItsOwnPlaceWithTheSameContents() {
        RoomFiles rooms = new RoomFiles();
        rooms.roomWith(", \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,3], " + ZOMBIE + "}]", "hall", 5, 5, 9, "n 2 1", "s 2 1");
        rooms.roomWith(", \"creatures\": [{\"name\": \"guard\", \"pos\": [2,1,3], \"groups\": [{\"creatures\": [{\"id\": \"minecraft:witch\", \"count\": 2}]}]}]",
                "cross", 7, 5, 7, "n 3 1", "e 3 1", "s 3 1", "w 3 1");
        StructureType type = rooms.start(RoomFiles.spec(RoomFiles.set()));
        assertTrue(type.enabled(), type.disabledReasons().toString());
        int three = 0;
        for (long seed = 0; seed < 200; seed++) {
            Template made = type.rooms().template(seed);
            if (made == null) {
                continue;
            }
            Set<String> names = new LinkedHashSet<>();
            int halls = 0;
            int alive = 0;
            for (CreaturePlace p : made.declarations().creatures()) {
                assertTrue(names.add(p.name()), p.name());
                Assembly.Piece piece = made.assembly().pieces().get(Integer.parseInt(p.name().split("/")[0]) - 1);
                CreatureContents.Place contents = type.creatures().of(made.assembly(), made.id(), p.name());
                boolean hall = piece.template().getPath().equals("hall");
                assertEquals(hall ? "minecraft:zombie" : "minecraft:witch", contents.groups().get(0).creatures().get(0).entry().id().toString());
                assertTrue(Box.ofSize(piece.x(), piece.y(), piece.z(), 9, 5, 9).contains(p.x(), p.y(), p.z()), p + " in " + piece);
                assertTrue(made.structureSpace().contains(p.x(), p.y(), p.z()));
                halls += hall ? 1 : 0;
                alive += hall ? 1 : 2;
            }
            assertEquals(made.assembly().pieces().stream().filter(p -> Arrays.asList("hall", "cross").contains(p.template().getPath())).count(), names.size());
            assertTrue(alive <= type.mostCreatures(), alive + " of " + type.mostCreatures());
            three += halls >= 3 ? 1 : 0;
        }
        assertTrue(three >= 10, "structures with the same room three times: " + three);
        // The start room, the treasure room and 13 crosses.
        assertEquals(26, type.mostCreatures());
        CreatureContents contents = type.creatures();
        assertNull(contents.of(type.rooms().template(1).assembly(), RoomFiles.id("start"), "99/guard"));
        assertNull(contents.of(Assembly.PLAIN, RoomFiles.id("start"), "guard"));
    }

    @Test
    void theMostRoomsWithCreaturesKeepTheLimitsOfTheSet() {
        RoomFiles rooms = new RoomFiles();
        Map<PieceFile, Long> number = new LinkedHashMap<>();
        for (String name : new String[] {"start", "hall", "cross", "corner", "tee", "big", "stairs", "cell", "treasure"}) {
            number.put(PieceFile.jar(RoomFiles.id(name)), 0L);
        }
        number.put(PieceFile.jar(RoomFiles.id("big")), 50L);
        number.put(PieceFile.jar(RoomFiles.id("start")), 7L);
        number.put(PieceFile.jar(RoomFiles.id("treasure")), 5L);
        number.put(PieceFile.jar(RoomFiles.id("cell")), 1L);
        // 15 rooms: the start room, one treasure room, two big ones at most and 11 cells.
        assertEquals(7 + 5 + 100 + 11, rooms.start(RoomFiles.spec(RoomFiles.set())).rooms().mostOf(number::get));
        RoomSet.Builder must = RoomSet.builder(RoomFiles.id("start")).room(RoomFiles.id("hall"), 1, 3, 3).room(RoomFiles.id("cell"), 1, 0, RoomSet.NO_LIMIT).rooms(4, 5);
        assertEquals(7 + 1, rooms.start(StructureTypeSpec.builder().randomRooms(must.build()).underground(10, 60).onMarker("loot", c -> { })).rooms().mostOf(number::get));
    }

    @Test
    void eachMiddleOfABridgeHasItsOwnPlace() {
        String level = "\"ground_level\": 1";
        files.put("test:end", 5, 4, 6, "{" + level + "}");
        files.put("test:mid", 5, 4, 4, "{\"format\": 3, " + level + ", \"creatures\": [{\"name\": \"troll\", \"pos\": [2,1,2], \"groups\": [{\"creatures\":"
                + " [{\"id\": \"minecraft:zombie\", \"count\": [1, 2]}]}]}]}");
        ResourceLocation end = new ResourceLocation("test:end");
        StructureType type = registry(StructureTypeSpec.builder().bridge(end, new ResourceLocation("test:mid"), end, 3).build()).get(TYPE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        Template bridge = type.bridge().longest();
        List<String> names = new ArrayList<>();
        for (CreaturePlace p : bridge.declarations().creatures()) {
            names.add(p.name() + " " + p.z());
            assertSame(type.creatures().of(bridge.assembly(), bridge.id(), "2/troll"), type.creatures().of(bridge.assembly(), bridge.id(), p.name()));
        }
        assertEquals(Arrays.asList("2/troll 8", "3/troll 12", "4/troll 16"), names);
        assertNotNull(type.creatures().of(bridge.assembly(), bridge.id(), "2/troll"));
        assertEquals(6, type.mostCreatures());
    }

    @Test
    void aFileOfAModAndOneOfThePackWithTheSameNameAreTwo() {
        Map<PieceFile, Template> both = new LinkedHashMap<>();
        ResourceLocation id = new ResourceLocation("test:crypt");
        both.put(PieceFile.jar(id), files.put("test:crypt", 5, 4, 5, place(ZOMBIE)).load("test:crypt").template);
        both.put(PieceFile.pack(id), files.put("test:crypt", 5, 4, 5, one("{\"id\": \"minecraft:witch\"}")).load("test:crypt").template);
        CreatureContents.Loading loading = new CreatureContents.Loading(files, Collections.<String, CreatureSet>emptyMap(), new ArrayList<>(), l -> { }, l -> { });
        both.forEach(loading::add);
        CreatureContents contents = loading.done();
        Assembly made = Assembly.of(Arrays.asList(new Assembly.Piece(id, Assembly.Source.PACK, 1, Collections.<String>emptyList()),
                new Assembly.Piece(id, Assembly.Source.JAR, 1, Collections.<String>emptyList(), 0, 0, 5, Rotation.NONE, true)));
        assertEquals("minecraft:witch", contents.of(made, id, "1/guard").groups().get(0).creatures().get(0).entry().id().toString());
        assertEquals("minecraft:zombie", contents.of(made, id, "2/guard").groups().get(0).creatures().get(0).entry().id().toString());
        Assembly opened = Assembly.opened(new Assembly.Piece(id, Assembly.Source.PACK, 1, Collections.singletonList("door")));
        assertEquals("minecraft:witch", contents.of(opened, id, "guard").groups().get(0).creatures().get(0).entry().id().toString());
    }

    // Creatures from code.

    private StructureType withCode(String sidecar, String place, CreatureSet set) {
        infos.clear();
        warnings.clear();
        files.put("test:crypt", 5, 4, 5, sidecar);
        return registry(StructureTypeSpec.builder().template(new ResourceLocation("test:crypt")).creatures(place, set).build()).get(TYPE);
    }

    private static String text(CreatureContents.Place p) {
        StringBuilder out = new StringBuilder(p.set() + " " + p.set().distance() + " " + p.set().spread() + " " + p.set().total() + " " + p.set().mostAlive() + " " + p.set().leastWait() + " " + p.set().mostWait());
        p.groups().forEach(g -> g.creatures().forEach(c -> out.append('|').append(g.weight()).append(' ').append(c.entry()).append(' ').append(c.body().data())));
        return out.toString().replaceAll("@[0-9a-f]+", "");
    }

    @Test
    void codeAndFileGiveTheSameCreatures() {
        CreatureSet set = CreatureSet.returning(20).mostAlive(4).wait(5, 9).distance(40).spread(3)
                .group(3, CreatureEntry.of(new ResourceLocation("minecraft:skeleton")).count(1, 2).withoutExtras(), CreatureEntry.of(new ResourceLocation("no:beast")).optional())
                .group(1, CreatureEntry.of(new ResourceLocation("minecraft:witch")).data("{CustomName:\"Boss\"}")).build();
        String inFile = text(contents(crypt(place("\"distance\": 40, \"spread\": 3, \"returns\": {\"total\": 20, \"most_alive\": 4, \"wait\": [5, 9]}, \"groups\": ["
                + "{\"weight\": 3, \"creatures\": [{\"id\": \"minecraft:skeleton\", \"count\": [1, 2], \"extras\": false}, {\"id\": \"no:beast\", \"optional\": true}]}, "
                + "{\"creatures\": [{\"id\": \"minecraft:witch\", \"data\": " + quoted("{CustomName:\"Boss\"}") + "}]}]")), "guard"));
        assertEquals(inFile, text(contents(withCode(place(""), "guard", set), "guard")));
        assertEquals(Collections.emptyList(), warnings, "nothing to warn about");
        assertTrue(inFile.contains("Boss") && inFile.contains("40 3 20 4 5 9"), inFile);
    }

    @Test
    void creaturesFromFileAndCodeTurnTheTypeOff() {
        CreatureSet set = CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("minecraft:witch"))).build();
        assertFalse(withCode(place(ZOMBIE), "guard", set).enabled());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("creature place guard gets its creatures twice")), warnings.toString());
    }

    @Test
    void codeForAPlaceThatNoTemplateHasIsWarnedAbout() {
        CreatureSet set = CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("minecraft:witch"))).build();
        assertTrue(withCode(place(ZOMBIE), "gaurd", set).enabled());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("gaurd")), warnings.toString());
        assertFalse(withCode(place(""), "gaurd", set).enabled(), "nobody gives the place of the file its creatures");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("for the place gaurd, but")), warnings.toString());
    }

    @Test
    void aNameInSeveralPiecesGetsTheSameCreaturesAndTheLastSetCounts() {
        String sidecar = "{\"format\": 3, \"ground_level\": 1, \"creatures\": [{\"name\": \"troll\", \"pos\": [2,1,2]}]}";
        files.put("test:end", 5, 4, 6, sidecar);
        files.put("test:mid", 5, 4, 4, sidecar);
        ResourceLocation end = new ResourceLocation("test:end");
        CreatureSet last = CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("minecraft:witch"))).build();
        StructureType type = registry(StructureTypeSpec.builder().bridge(end, new ResourceLocation("test:mid"), end, 3)
                .creatures("troll", CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("minecraft:zombie"))).build()).creatures("troll", last).build()).get(TYPE);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        Template bridge = type.bridge().longest();
        assertEquals(5, bridge.declarations().creatures().size());
        for (CreaturePlace p : bridge.declarations().creatures()) {
            assertSame(last, type.creatures().of(bridge.assembly(), bridge.id(), p.name()).set(), p.name());
        }
    }

    @Test
    void anUnusableTemplateIsNotSaidToHaveNoSuchPlace() {
        CreatureSet set = CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("minecraft:zombie"))).build();
        StructureType type = registry(StructureTypeSpec.builder().template(new ResourceLocation("test:missing")).creatures("guard", set).build()).get(TYPE);
        assertFalse(type.enabled());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("no usable template declares")), warnings.toString());
    }

    @Test
    void nullFromTheCodeTurnsOnlyTheTypeOff() {
        assertFalse(withCode(place(""), "guard", null).enabled());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("creature place guard gets null")), warnings.toString());
        assertFalse(withCode(place(""), "guard", CreatureSet.once().group(1, (CreatureEntry) null).build()).enabled());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("creature place guard has null as a creature")), warnings.toString());
    }

    // Many creatures.

    /** Whether the warning names this number of living creatures; 0 for no warning. */
    private void living(int number, String sidecar) {
        StructureType type = crypt(sidecar);
        assertTrue(type.enabled(), warnings.toString());
        assertEquals(number > 100 ? 1 : 0, warnings.size(), warnings.toString());
        assertEquals(number, type.mostCreatures());
        assertTrue(number <= 100 || warnings.get(0).contains("up to " + number + " living"), warnings.toString());
    }

    private static String many(int count, int riders) {
        StringBuilder data = new StringBuilder();
        for (int i = 0; i < riders; i++) {
            data.append(i == 0 ? "" : ",").append("{id:\"minecraft:skeleton\"}");
        }
        return "{\"id\": \"minecraft:zombie\", \"count\": " + count + (riders == 0 ? "" : ", \"data\": " + quoted("{Passengers:[" + data + "]}")) + "}";
    }

    @Test
    void theNumberOfLivingCreaturesCountsPlacesAndRidersButOneGroupAndOneTemplate() {
        String guard = "{\"name\": \"%s\", \"pos\": [2,1,2], \"groups\": [{\"creatures\": [%s]}]}";
        living(120, "{\"format\": 3, \"creatures\": [" + String.format(guard, "a", many(60, 0)) + ", " + String.format(guard, "b", many(60, 0)) + "]}");
        living(70, place("\"groups\": [{\"creatures\": [" + many(60, 0) + "]}, {\"creatures\": [" + many(70, 0) + "]}]"));
        living(100, one(many(50, 1)));
        living(102, one(many(51, 1)));
        living(152, one(many(50, 2) + ", " + many(2, 0)));
        living(102, place("\"returns\": {\"total\": \"no_end\", \"most_alive\": 51}, \"groups\": [{\"creatures\": [" + many(1, 1) + "]}, {\"creatures\": [" + many(1, 0) + "]}]"));
        living(6, place("\"returns\": {\"total\": 3, \"most_alive\": 80}, \"groups\": [{\"creatures\": [" + many(1, 1) + "]}]"));

        living(3, one("{\"id\": \"minecraft:zombie\", \"data\": " + quoted("{Passengers:[{id:\"minecraft:skeleton\",Passengers:[{id:\"minecraft:skeleton\"}]}]}") + "}"));
        CreatureEntry gone = CreatureEntry.of(new ResourceLocation("gone:dragon")).data("{Passengers:[{id:\"minecraft:skeleton\"},{id:\"minecraft:skeleton\"}]}").optional();
        CreatureEntry zombie = CreatureEntry.of(new ResourceLocation("minecraft:zombie"));
        assertEquals(4, CreatureContents.check("place", CreatureSet.returning(20).group(1, zombie, gone).build(), files, new ArrayList<>(), l -> { }, l -> { }).mostLiving());

        files.put("test:one", 5, 4, 5, one(many(60, 0)));
        files.put("test:two", 5, 4, 5, one(many(80, 0)));
        assertEquals(80, registry(StructureTypeSpec.builder().template(new ResourceLocation("test:one")).template(new ResourceLocation("test:two")).build()).get(TYPE).mostCreatures());
    }

    @Test
    void moreThanAHundredLivingCreaturesAreWarnedAbout() {
        assertTrue(crypt(one("{\"id\": \"minecraft:zombie\", \"count\": [1, 100]}")).enabled());
        assertEquals(new ArrayList<String>(), warnings);
        assertTrue(crypt(one("{\"id\": \"minecraft:zombie\", \"count\": [1, 101]}")).enabled(), "only a warning");
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("test:crypt") && warnings.get(0).contains("101"), warnings.toString());
        crypt(place("\"returns\": {\"total\": 5000, \"most_alive\": 100}, " + ZOMBIE));
        assertEquals(new ArrayList<String>(), warnings);
        crypt(place("\"returns\": {\"total\": \"no_end\", \"most_alive\": 101}, " + ZOMBIE));
        assertEquals(1, warnings.size(), warnings.toString());
        crypt(place("\"returns\": {\"total\": 3, \"most_alive\": 101}, " + ZOMBIE));
        assertEquals(new ArrayList<String>(), warnings, "never more than the total");
        crypt(place("\"groups\": [{\"creatures\": [{\"id\": \"minecraft:zombie\", \"count\": 2147483647}, {\"id\": \"minecraft:witch\", \"count\": 2147483647}]}]"));
        assertTrue(warnings.get(0).contains("4294967294"), warnings.toString());
    }
}
