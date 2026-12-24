package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** Marked doors: how they are written and read, which are refused, and what opening one makes of a template. */
class DoorTest {

    /** The middle of the north side of a template of 7 by 5 by 7. */
    private static final String NORTH = "{\"name\": \"front\", \"cells\": [[3,1,0],[3,2,0]], \"kind\": \"way_in\"}";
    /** Air behind that door, so nothing is noted about it. */
    private static final String[] ROOM = {"3,1,1 air", "3,2,1 air"};
    private static final String CLEAR = "\"clear\": [[[3,1,1],[3,2,1]]]";

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static String doors(String... entries) {
        return "{\"format\": 2, " + CLEAR + ", \"doors\": [" + String.join(", ", entries) + "]}";
    }

    private static String door(String name, String cells) {
        return "{\"name\": \"" + name + "\", \"cells\": " + cells + "}";
    }

    private static TemplateReader.Result load(String sidecar, String... blocks) {
        List<String> all = new ArrayList<>(java.util.Arrays.asList(ROOM));
        all.addAll(java.util.Arrays.asList(blocks));
        return new BlockFiles().put("test:hall", 7, 5, 7, sidecar, all.toArray(new String[0])).load("test:hall");
    }

    private static void assertRefused(String part, String sidecar, String... blocks) {
        TemplateReader.Result result = load(sidecar, blocks);
        assertNull(result.template, part);
        assertTrue(result.problems.stream().anyMatch(p -> p.contains(part)), "expected \"" + part + "\" but got " + result.problems);
    }

    @Test
    void aSoundDoorIsReadWithItsSideAndNothingIsNoted() {
        TemplateReader.Result result = load(doors(NORTH, door("east-1", "[[6,1,2],[6,3,4]]")), "5,1,2 air");
        assertEquals(Collections.<String>emptyList(), result.problems);
        Door front = result.template.declarations().door("front");
        assertEquals(Box.between(3, 1, 0, 3, 2, 0), front.cells());
        assertEquals(Door.WAY_IN, front.kind());
        assertEquals(2, front.side(result.template.bounds()), "north");
        Door east = result.template.declarations().door("east-1");
        assertEquals(Door.ROOM, east.kind(), "a door that names no kind joins rooms");
        assertEquals(3, east.side(result.template.bounds()), "east");
        // Only the east door has a wall behind it.
        assertEquals(1, result.notes.size(), result.notes.toString());
        assertTrue(result.notes.get(0).contains("east-1") && result.notes.get(0).contains("9 cell(s)"), result.notes.toString());
        // A clear space does not take away a block of the template itself.
        List<String> walled = load(doors(NORTH), "3,2,1 planks").notes;
        assertEquals(1, walled.size(), walled.toString());
        assertTrue(walled.get(0).contains("1 cell(s)") && walled.get(0).contains("3,2,1"), walled.toString());
    }

    @Test
    void aChestKeepsItsPlaceAndDataWhenADoorBeforeItIsOpened() {
        Template file = load(doors(NORTH), "2,3,5 chest").template;
        Template open = file.opened(file.declarations().doors(), Assembly.opened(new Assembly.Piece(file.id(), Assembly.Source.JAR, file.identity(),
                Collections.singletonList("front"))));
        int chests = 0;
        for (TemplateBlock b : open.blocks()) {
            assertEquals(b.x() == 2 && b.y() == 3 && b.z() == 5, b.tileData() != null, b.x() + "," + b.y() + "," + b.z());
            chests += b.tileData() != null ? 1 : 0;
        }
        assertEquals(1, chests);
    }

    @Test
    void theOtherTwoSidesAreKnownToo() {
        Box hall = Box.between(0, 0, 0, 6, 4, 6);
        assertEquals(0, new Door("a", Box.between(1, 0, 6, 4, 2, 6), "room").side(hall), "south");
        assertEquals(1, new Door("a", Box.between(0, 0, 2, 0, 2, 4), "room").side(hall), "west");
        assertEquals(1, new Door("a", Box.between(0, 0, 3, 0, 1, 3), "room").side(hall), "a door one wide in the west is not also flat in the north");
        assertEquals(-1, new Door("a", Box.between(0, 0, 0, 0, 1, 0), "room").side(hall), "a corner is in two sides");
    }

    @Test
    void aDoorInAWrongPlaceIsRefusedWithTheReason() {
        assertRefused("is inside the template", doors(door("d", "[[3,1,1],[3,2,1]]")));
        assertRefused("is outside the template", doors(door("d", "[[3,1,-1],[3,2,-1]]")));
        assertRefused("across a corner", doors(door("d", "[[0,1,0],[0,2,0]]")));
        assertRefused("across a corner", doors(door("d", "[[0,1,0],[3,2,0]]")));
        assertRefused("is not flat in one outer side", doors(door("d", "[[3,1,0],[3,2,1]]")));
        assertRefused("is 1 high", doors(door("d", "[[3,1,0],[4,1,0]]")));
        assertRefused("more than once", doors(NORTH, door("front", "[[5,1,6],[5,2,6]]")));
        assertRefused("meets door front", doors(NORTH, door("d", "[[2,2,0],[3,3,0]]")));
    }

    @Test
    void whatOpeningADoorWouldLoseRefusesIt() {
        assertRefused("holds marker loot", "{\"format\": 2, \"markers\": [{\"name\": \"loot\", \"pos\": [3,1,0]}], \"doors\": [" + NORTH + "]}");
        assertRefused("meets a preserve space", "{\"format\": 2, \"preserve\": [[[3,1,0],[3,1,0]]], \"doors\": [" + NORTH + "]}", "3,1,0 air");
        assertRefused("a block with saved data", doors(NORTH), "3,1,0 chest");
        assertRefused("carries minecraft:torch at 3,1,1", doors(NORTH), "3,1,1 torch[facing=south]");
        assertRefused("carries minecraft:ladder at 3,2,1", doors(NORTH), "3,2,1 ladder[facing=south]");
        assertRefused("carries minecraft:sand at 3,3,0", doors(NORTH), "3,3,0 sand");
        assertRefused("carries minecraft:carpet at 3,3,0", doors(NORTH), "3,3,0 carpet");
        assertRefused("carries minecraft:dragon_egg at 3,3,0", doors(NORTH), "3,3,0 dragon_egg");
        // The same blocks that hold on to something else stay.
        assertNotNull(load(doors(NORTH), "3,1,1 torch[facing=up]").template);
        assertNotNull(load(doors(NORTH), "2,1,1 torch[facing=west]", "2,3,0 sand").template);
        assertNotNull(load(doors(NORTH), "3,1,0 planks", "3,2,0 torch[facing=up]").template, "what stands in the door goes with it");
    }

    @Test
    void theSidecarSaysWhichFormatItNeeds() {
        List<String> problems = new ArrayList<>();
        SidecarReader.read(new StringReader("{\"format\": 1, \"doors\": [" + NORTH + "]}"), problems);
        assertTrue(problems.stream().anyMatch(p -> p.contains("format")), "release 1.3.0 would refuse the key by its name only: " + problems);
        for (String wrong : new String[] {"{\"cells\": [[3,1,0],[3,2,0]]}", door("Front", "[[3,1,0],[3,2,0]]"), "{\"name\": \"a\"}", "5",
                "{\"name\": \"a\", \"cells\": [[3,1,0],[3,2,0]], \"kind\": \"a b\"}", "{\"name\": \"a\", \"cells\": [[3,1,0],[3,2,0]], \"side\": \"east\"}"}) {
            problems.clear();
            SidecarReader.read(new StringReader("{\"format\": 2, \"doors\": [" + wrong + "]}"), problems);
            assertFalse(problems.isEmpty(), wrong);
        }
        Declarations d = Declarations.none().withDoor(new Door("a", Box.between(3, 1, 0, 3, 2, 0), "way_in"))
                .withDoor(new Door("b", Box.between(0, 1, 3, 0, 2, 3), "room"));
        problems.clear();
        String text = SidecarWriter.write(d);
        Declarations back = SidecarReader.read(new StringReader(text), problems);
        assertEquals(Collections.<String>emptyList(), problems);
        assertTrue(text.contains("\"format\": 2"), text);
        assertEquals("[a " + d.door("a").cells() + " kind way_in, b " + d.door("b").cells() + " kind room]", back.doors().toString());
        assertTrue(SidecarWriter.write(d.withDoors(Collections.<Door>emptyList())).contains("\"format\": 1"), "a file without doors is read by every release");
        // As release 1.3.0 wrote it, byte for byte.
        assertEquals("{\n  \"format\": 1,\n  \"ground_level\": 2,\n  \"markers\": [\n    {\n      \"name\": \"m\",\n      \"pos\": [\n        1,\n        2,\n        3\n"
                + "      ],\n      \"facing\": \"south\"\n    }\n  ]\n}\n", SidecarWriter.write(Declarations.none().withGroundLevel(2).withMarker(new Marker("m", 1, 2, 3, 0))));

        // The same name replaces, in its place; other changes keep the doors.
        assertEquals("[a " + Box.between(5, 1, 0, 5, 2, 0) + " kind room, b " + d.door("b").cells() + " kind room]",
                d.withDoor(new Door("a", Box.between(5, 1, 0, 5, 2, 0), "room")).withGroundLevel(1).withSpace(Declarations.Space.CLEAR, Box.between(1, 1, 1, 1, 1, 1))
                        .withMarker(new Marker("m", 1, 1, 1, 0)).withAccess(new AccessVolume(Box.between(1, 1, 1, 1, 1, 1),
                                com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty())).doors().toString());
        assertEquals("b", d.withoutDoor("a").doors().get(0).name());
        assertNull(d.withoutDoor("c"));
    }

    @Test
    void theFrontIsWrittenReadKeptAndTurned() {
        Declarations d = Declarations.none().withFront(3);
        List<String> problems = new ArrayList<>();
        String text = SidecarWriter.write(d);
        assertTrue(text.contains("\"front\": \"east\"") && text.contains("\"format\": 2"), text);
        assertEquals(3, SidecarReader.read(new StringReader(text), problems).front());
        assertEquals(Collections.<String>emptyList(), problems);
        assertTrue(SidecarWriter.write(d.withFront(Declarations.NO_FRONT)).contains("\"format\": 1"));
        Declarations changed = d.withGroundLevel(1).withSpace(Declarations.Space.CLEAR, Box.between(1, 1, 1, 1, 1, 1)).withMarker(new Marker("m", 1, 1, 1, 0))
                .withAccess(new AccessVolume(Box.between(1, 1, 1, 1, 1, 1), com.mahghuuuls.structureabstractions.geometry.VolumeSet.empty()))
                .withDoor(new Door("a", Box.between(3, 1, 0, 3, 2, 0), "way_in"));
        assertEquals(3, changed.front());
        assertEquals(3, changed.withoutDoor("a").withoutAccess(0).withoutMarker("m").front());
        // A front makes another template of it, and no front leaves the number of older versions.
        Template plain = load(doors(NORTH)).template;
        Template north = load(doors(NORTH).replace("{\"format\": 2", "{\"format\": 2, \"front\": \"north\"")).template;
        Template south = load(doors(NORTH).replace("{\"format\": 2", "{\"format\": 2, \"front\": \"south\"")).template;
        assertNotEquals(plain.identity(), north.identity());
        assertNotEquals(south.identity(), north.identity());
        // 7 by 7: a third is 2 deep. A quarter turn clockwise takes north to east.
        assertEquals(Box.between(0, 0, 0, 6, 4, 1), north.view(Rotation.NONE).frontThird());
        assertEquals(Box.between(0, 0, 5, 6, 4, 6), north.view(Rotation.NONE).backThird());
        assertEquals(3, north.view(Rotation.CLOCKWISE_90).front());
        assertEquals(Box.between(5, 0, 0, 6, 4, 6), north.view(Rotation.CLOCKWISE_90).frontThird());
        assertEquals(Box.between(0, 0, 0, 1, 4, 6), north.view(Rotation.CLOCKWISE_90).backThird());
        assertEquals(Declarations.NO_FRONT, plain.view(Rotation.CLOCKWISE_90).front());
    }

    @Test
    void anOpenedDoorIsAHoleAndEverythingElseStays() {
        Template file = load(doors(NORTH, door("west", "[[0,1,3],[0,2,3]]"))).template;
        StructureType type = new StructureType(new ResourceLocation("test:hall"), StructureTypeSpec.builder().template(file.id()).build(),
                Collections.singletonList(file), EnumSet.allOf(Rotation.class), Collections.<String>emptyList());
        assertNull(type.opened(file, Collections.singletonList("none")));
        Template open = type.opened(file, Collections.singletonList("front"));
        assertEquals(file.id(), open.id());
        assertEquals(file.blocks().size() - 2, open.blocks().size());
        for (TemplateBlock b : open.blocks()) {
            assertFalse(b.x() == 3 && b.z() == 0 && (b.y() == 1 || b.y() == 2), "no block in the door");
            assertTrue(b.air() || b.state().getBlock() == Blocks.STONEBRICK);
        }
        assertTrue(open.declarations().clear().contains(3, 1, 0) && open.declarations().clear().contains(3, 2, 0));
        assertEquals("west", open.declarations().doors().get(0).name(), "a closed door stays marked");
        assertEquals(1, open.declarations().doors().size());
        assertEquals(file.structureSpace(), open.structureSpace(), "it occupies the same");
        assertEquals(file.bounds(), open.bounds());
        assertNotEquals(file.identity(), open.identity());
        assertNotEquals(open.identity(), type.opened(file, Collections.singletonList("west")).identity());
        assertEquals("[test:hall open front]", open.assembly().toString());
        assertTrue(file.assembly().isPlain());
        for (Rotation r : Rotation.values()) {
            assertEquals(file.view(r).whole(), open.view(r).whole(), "turned by " + r);
        }
        // The door in the middle of the north side goes to the east, the south and the west side.
        int[][] turned = {{3, 0}, {6, 3}, {3, 6}, {0, 3}};
        Rotation[] turns = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.CLOCKWISE_270};
        for (int i = 0; i < turns.length; i++) {
            Box door = Box.between(turned[i][0], 1, turned[i][1], turned[i][0], 2, turned[i][1]);
            assertTrue(open.view(turns[i]).clear().contains(door.minX(), 1, door.minZ()) && open.view(turns[i]).clear().contains(door.minX(), 2, door.minZ()),
                    "turned by " + turns[i] + ": " + open.view(turns[i]).clear());
            assertFalse(file.view(turns[i]).clear().contains(door.minX(), 1, door.minZ()));
        }
    }

    @Test
    void aDoorThatIsAllTheTemplateHasOnASideKeepsTheSpaceOfTheFile() {
        // The only blocks at z 0 are in the door, so without them the body would end at z 1.
        List<String> holes = new ArrayList<>();
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                if (x != 1 || y == 0) {
                    holes.add(x + "," + y + ",0 air");
                }
            }
        }
        Template file = new BlockFiles().put("test:porch", 3, 3, 3, "{\"format\": 2, \"doors\": [" + door("d", "[[1,1,0],[1,2,0]]") + "]}",
                holes.toArray(new String[0])).load("test:porch").template;
        Template open = file.opened(file.declarations().doors(), Assembly.opened(new Assembly.Piece(file.id(), Assembly.Source.JAR, file.identity(),
                Collections.singletonList("d"))));
        assertEquals(file.structureSpace(), open.structureSpace());
        assertEquals(0, open.structureSpace().bounds().minZ());
    }

    @Test
    void aTemplateWithoutDoorsHasTheNumberItAlwaysHad() {
        Template plain = load("{" + CLEAR + "}").template;
        Template marked = load(doors(NORTH)).template;
        assertNotEquals(plain.identity(), marked.identity());
        assertEquals(plain.identity(), load("{\"format\": 2, " + CLEAR + ", \"doors\": []}").template.identity());
        // Written down from the code of release 1.3.0 for this very template.
        assertEquals(IDENTITY_IN_130, plain.identity());
    }

    private static final long IDENTITY_IN_130 = -5876180728723989455L;
}
