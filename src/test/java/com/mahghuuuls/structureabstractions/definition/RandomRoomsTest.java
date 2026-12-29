package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.init.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.mahghuuuls.structureabstractions.definition.RoomFiles.id;
import static com.mahghuuuls.structureabstractions.definition.RoomFiles.set;
import static com.mahghuuuls.structureabstractions.definition.RoomFiles.spec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomRoomsTest {

    private RoomFiles rooms = new RoomFiles();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private LoadedRooms loaded(StructureTypeSpec.Builder spec) {
        StructureType type = rooms.start(spec);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        return type.rooms();
    }

    /** Why the type cannot be used; one WARN line says the same. */
    private String refused(StructureTypeSpec.Builder spec) {
        StructureType type = rooms.start(spec);
        assertFalse(type.enabled());
        String why = String.join("; ", type.disabledReasons());
        assertTrue(rooms.warnings.get(rooms.warnings.size() - 1).contains(why), rooms.warnings.toString());
        return why;
    }

    private static int[] sides(int side) {
        return new int[][] {{0, 1}, {-1, 0}, {0, -1}, {1, 0}}[side];
    }

    /** Asks everything that is promised of an arrangement, without the code that made it: its doors are found in the files again. */
    private static void assertSound(LoadedRooms set, Assembly made, String where) {
        RoomSet asked = set.set();
        List<Assembly.Piece> pieces = made.pieces();
        List<Box> boxes = new ArrayList<>();
        Map<String, Integer> openAt = new HashMap<>();
        Map<String, Integer> count = new HashMap<>();
        Box all = null;
        for (int i = 0; i < pieces.size(); i++) {
            Assembly.Piece p = pieces.get(i);
            Template file = set.files().get(BridgeSet.file(p));
            boolean across = p.turn().quarterTurns() % 2 == 1;
            Box box = Box.ofSize(p.x(), p.y(), p.z(), across ? file.sizeZ() : file.sizeX(), file.sizeY(), across ? file.sizeX() : file.sizeZ());
            for (Box other : boxes) {
                assertFalse(other.intersects(box), () -> where + " overlaps: " + pieces);
            }
            boxes.add(box);
            all = all == null ? box : all.union(box);
            if (i > 0) {
                count.merge(p.template().toString(), 1, Integer::sum);
            }
            TemplateView turned = file.view(p.turn());
            for (Door door : turned.doors()) {
                if (p.openDoors().contains(door.name())) {
                    Box c = door.cells().offset(p.x(), p.y(), p.z());
                    assertNull(openAt.put(c.toString(), i), () -> where + ": two rooms with one door");
                }
            }
        }
        assertEquals(id("start"), pieces.get(0).template());
        assertTrue(all.minX() == 0 && all.minY() == 0 && all.minZ() == 0, all.toString());
        assertTrue(all.sizeX() <= asked.width() && all.sizeZ() <= asked.width() && all.sizeY() <= set.height(), where + ": " + all);
        assertTrue(pieces.size() >= asked.leastRooms() && pieces.size() <= asked.mostRooms(), where + " has " + pieces.size() + " rooms");
        for (RoomSet.Room room : asked.rooms()) {
            int has = count.getOrDefault(room.file().template().toString(), 0);
            assertTrue(has >= room.least() && has <= room.most(), where + " has " + has + " of " + room.file());
        }
        // Every open door lies against an open door of another room, and the start room leads to every room.
        Map<Integer, Set<Integer>> next = new HashMap<>();
        for (int i = 0; i < pieces.size(); i++) {
            Assembly.Piece p = pieces.get(i);
            Template file = set.files().get(BridgeSet.file(p));
            for (Door door : file.view(p.turn()).doors()) {
                if (p.openDoors().contains(door.name())) {
                    int[] out = sides(door.side(file.view(p.turn()).whole()));
                    Integer other = openAt.get(door.cells().offset(p.x() + out[0], p.y(), p.z() + out[1]).toString());
                    assertNotNull(other, () -> where + ": door " + door + " leads nowhere: " + pieces);
                    next.computeIfAbsent(i, k -> new HashSet<>()).add(other);
                    Assembly.Piece q = pieces.get(other);
                    for (Door lead : set.files().get(BridgeSet.file(q)).view(q.turn()).doors()) {
                        if (q.openDoors().contains(lead.name()) && lead.cells().offset(q.x(), q.y(), q.z()).toString().equals(door.cells().offset(p.x() + out[0], p.y(), p.z() + out[1]).toString())) {
                            assertEquals(door.kind(), lead.kind(), () -> where + ": doors of two kinds joined: " + pieces);
                        }
                    }
                }
            }
        }
        Deque<Integer> waiting = new ArrayDeque<>();
        Set<Integer> reached = new HashSet<>();
        waiting.add(0);
        while (!waiting.isEmpty()) {
            int at = waiting.poll();
            if (reached.add(at)) {
                waiting.addAll(next.getOrDefault(at, new HashSet<>()));
            }
        }
        assertEquals(pieces.size(), reached.size(), where + ": a room cannot be reached");
        assertEquals(2 * (pieces.size() - 1), openAt.size(), where);
    }

    /** How many of ten thousand seeds have no arrangement; every other is sound. */
    private int without(String name, LoadedRooms set) {
        int none = 0;
        int more = 0;
        long start = System.nanoTime();
        List<RoomLayout.Result> results = new ArrayList<>();
        for (long seed = 0; seed < 10_000; seed++) {
            results.add(set.layout().of(seed));
        }
        long time = System.nanoTime() - start;
        long total = 0;
        for (int seed = 0; seed < results.size(); seed++) {
            RoomLayout.Result r = results.get(seed);
            if (r == null) {
                none++;
                continue;
            }
            more += r.tries > 1 ? 1 : 0;
            total += r.rooms.size();
            assertSound(set, set.assembly(r), name + " seed " + seed);
        }
        System.out.println("ROOMS " + name + ": no layout " + none + ", more than one try " + more + " of 10000, rooms on average " + total / Math.max(1, 10_000 - none)
                + ", one seed " + time / 10_000_000 / 1000.0 + " ms");
        return none;
    }

    @Test
    void tenThousandSeedsGiveSoundRoomsAndThePilotsSetAlmostAlwaysWorks() {
        assertTrue(without("pilot", loaded(spec(set()))) < 100);
        without("pilot 48 wide", loaded(spec(set().size(48, 0))));
        without("pilot 60 rooms", loaded(spec(set().rooms(60, 60).size(128, 0)).underground(10, 80)));
    }

    @Test
    void aStartRoomWithOneDoorStillGetsEveryRoomItMustHave() {
        rooms.room("start", 5, 5, 5, "n 2 1");
        RoomSet.Builder one = RoomSet.builder(id("start"));
        for (String name : new String[] {"cell", "treasure", "hall", "cross", "corner", "tee", "stairs"}) {
            one.room(id(name), 1, 1, 1);
        }
        assertEquals(0, without("one door", loaded(spec(one.rooms(1, 8)))), "its last door is kept for the rest");
        // A chain of rooms with two doors that ends in a dead end.
        RoomSet.Builder chain = RoomSet.builder(id("start")).room(id("hall"), 1, 3, 5).room(id("corner"), 1, 2, 4).room(id("cell"), 5, 1, 1).rooms(7, 11);
        assertEquals(0, without("chain", loaded(spec(chain))), "the chain is never closed too early");
    }

    /** Large joined templates are forgotten, the oldest first, and made again the same. */
    @Test
    void joinedTemplatesAreKeptUpToSoMuchMemory() {
        LoadedRooms all = loaded(spec(set().rooms(60, 60).size(128, 0)).underground(10, 80));
        long three = all.template(1).memory() + all.template(2).memory() + all.template(3).memory();
        LoadedRooms set = new LoadedRooms(all.set(), all.files(), all.height(), 0, three);
        Template first = set.template(1);
        Template second = set.template(2);
        set.template(3);
        assertSame(first, set.template(1), "three fit");
        assertEquals(three, set.keptMemory());
        for (long seed = 4; seed < 40; seed++) {
            Template now = set.template(seed);
            assertSame(now, set.template(seed));
            assertTrue(set.keptMemory() <= three || set.keptMemory() == now.memory(), "seed " + seed + " " + set.keptMemory());
        }
        assertNotSame(second, set.template(2));
        assertEquals(second.identity(), set.template(2).identity());

        LoadedRooms one = new LoadedRooms(all.set(), all.files(), all.height(), 0, 1);
        Template last = one.template(1);
        assertSame(last, one.template(1), "the last one always stays");
        one.template(2);
        assertNotSame(last, one.template(1));
    }

    /** Planning asks for the size of hundreds of structures again and again, so a size must not cost a join. */
    @Test
    void theSizeOfASeedIsKnownWithoutJoiningItsRooms() {
        LoadedRooms all = loaded(spec(set().rooms(60, 60).size(128, 0)).underground(10, 80));
        LoadedRooms one = new LoadedRooms(all.set(), all.files(), all.height(), 0, 1);
        for (long seed = 1; seed <= 5; seed++) {
            assertEquals(all.template(seed).bounds(), one.bounds(seed));
        }
        assertEquals(0, one.keptMemory(), "none of them was joined");
    }

    /** It is found when the set is loaded, not in the middle of world generation. */
    @Test
    void aRoomThatCannotBeTurnedDisablesTheType() {
        RoomFiles.Brittle block = new RoomFiles.Brittle();
        rooms.walls = block.getDefaultState();
        StructureType type = rooms.start(spec(set()));
        assertFalse(type.enabled());
        String why = type.disabledReasons().toString();
        assertTrue(type.disabledReasons().size() == 1 && why.contains("test:hall") && why.contains("180") && why.contains("no such side"), why);
        block.whole = true;
        assertTrue(rooms.start(spec(set())).enabled());
    }

    @Test
    void aSeedGivesTheSameRoomsInEveryVersionOnEveryMachine() {
        LoadedRooms set = loaded(spec(set()));
        long number = 0;
        Set<Long> lists = new HashSet<>();
        for (long seed = 0; seed < 1000; seed++) {
            RoomLayout.Result r = set.layout().of(seed * 7919 - 500);
            StringBuilder text = new StringBuilder();
            for (RoomLayout.Placed p : r.rooms) {
                text.append(p.room).append(' ').append(p.turn.ordinal()).append(' ').append(p.box).append(' ').append(p.openDoors).append(';');
            }
            number = number * 31 + text.toString().hashCode();
            lists.add((long) text.toString().hashCode());
        }
        assertTrue(lists.size() > 990, "seeds differ: " + lists.size());
        // Never change this number: it stands for what worlds already have beside their new land.
        assertEquals(1410233351273644853L, number);
    }

    @Test
    void theJoinedRoomsHaveTheirDoorsOpenAndAllOthersClosed() {
        LoadedRooms set = loaded(spec(set()));
        for (long seed = 0; seed < 40; seed++) {
            Template joined = set.template(seed);
            assertSame(joined, set.template(seed));
            assertEquals(id("start"), joined.id());
            Set<String> solid = new HashSet<>();
            for (TemplateBlock b : joined.blocks()) {
                if (!b.air()) {
                    assertTrue(solid.add(b.x() + " " + b.y() + " " + b.z()), "two blocks at one place");
                }
            }
            int doors = 0;
            int closed = 0;
            Set<String> ways = new HashSet<>();
            for (Door door : joined.declarations().doors()) {
                ways.add(door.kind().equals(Door.WAY_IN) ? door.name() : "");
            }
            for (Assembly.Piece p : joined.assembly().pieces()) {
                for (Door door : set.files().get(BridgeSet.file(p)).view(p.turn()).doors()) {
                    Box c = door.cells().offset(p.x(), p.y(), p.z());
                    boolean open = p.openDoors().contains(door.name());
                    doors += open ? 1 : 0;
                    closed += open ? 0 : 1;
                    for (int y = c.minY(); y <= c.maxY(); y++) {
                        assertEquals(!open, solid.contains(c.minX() + " " + y + " " + c.minZ()), "seed " + seed + " " + door);
                    }
                }
            }
            assertEquals(2 * (joined.assembly().pieces().size() - 1), doors);
            assertTrue(closed > 0 && ways.contains("1/w"), ways.toString());
            assertTrue(joined.structureSpace().boxes().size() >= joined.assembly().pieces().size(), "each room has its own space in the rock");
            assertEquals(joined.assembly().pieces().size(), joined.declarations().markers().size());
        }
    }

    @Test
    void aDoorOfADifferentKindOrSizeNeverJoins() {
        rooms.room("treasure", 7, 5, 7, "n 3 1 secret");
        assertEquals("door n of template test:treasure joins no door of another room: none has the kind secret and is 1 wide and 2 high", refused(spec(set())));
        rooms.room("treasure", 7, 5, 7, "n 3 1");
        // Two copies of a room can meet each other, but nothing leads there.
        rooms.room("cell", 5, 5, 5, "n 2 1 secret", "s 2 1 secret");
        assertEquals("template test:cell can never be joined, directly or through other rooms, to the start room", refused(spec(set())));
        rooms.room("cell", 5, 5, 5, "n 2 1 secret", "s 2 1");
        LoadedRooms set = loaded(spec(set()));
        assertTrue(without("secret doors", set) < 100);
        for (long seed = 0; seed < 500; seed++) {
            for (Assembly.Piece p : set.template(seed).assembly().pieces()) {
                for (Assembly.Piece q : p.template().equals(id("cell")) && p.openDoors().contains("n") ? set.template(seed).assembly().pieces() : new ArrayList<Assembly.Piece>()) {
                    if (q != p && q.openDoors().contains("n") && q.template().equals(id("cell"))) {
                        return;
                    }
                }
            }
        }
        throw new AssertionError("no secret door was ever joined to another");
    }

    @Test
    void aSetThatCannotWorkIsNamedAtTheStart() {
        assertEquals("it has both templates and random rooms; a type has either templates or pieces", refused(spec(set()).template(id("start"))));
        assertTrue(refused(spec(set()).bridge(id("hall"), id("hall"), id("hall"), 3)).contains("both the pieces of a bridge and random rooms"));
        assertTrue(refused(spec(set()).sky(100, 150)).contains("random rooms stand underground only"));
        assertEquals("randomRooms with a number of rooms from 6 to 61 is not possible; it must lie within 1 to 60", refused(spec(set().rooms(6, 61))));
        assertEquals("randomRooms with a number of rooms from 7 to 6 is not possible; it must lie within 1 to 60", refused(spec(set().rooms(7, 6))));
        assertTrue(refused(spec(set().size(129, 0))).contains("is outside 1 to 128"));
        assertTrue(refused(spec(RoomSet.builder(id("start")))).contains("has a start room only"));
        assertEquals("randomRooms has the room test:cell with weight 0; it must be 1 to 1000000", refused(spec(set().room(id("cell"), 0, 0, 3))));
        assertEquals("randomRooms has the room test:cell, wanted from 3 to 2 times, which is not possible", refused(spec(set().room(id("cell"), 1, 3, 2))));
        assertEquals("its start room and the smallest numbers of its rooms make 17 rooms; the most allowed is 15", refused(spec(set().room(id("cell"), 1, 15, 20))));
        assertTrue(refused(spec(set().size(10, 0))).contains("template test:big is 11 by 11 and 7 high; the largest size of the whole structure is 10 by 10 and 51 high"));
        assertTrue(refused(spec(set().size(64, 9))).contains("template test:stairs is 5 by 9 and 10 high"));
        assertTrue(refused(spec(set().size(100, 0)).surfacePath(64)).contains("can take more than 128 columns"));
        rooms.files.remove("test:tee");
        assertTrue(refused(spec(set())).contains("template test:tee not found at"));
        assertNull(rooms.start(spec(set())).rooms());
    }

    @Test
    void theTrialAtTheStartDisablesOrWarns() {
        // Nine rooms of 7 by 7 have no place in 14 by 14 columns with one level.
        String why = refused(spec(RoomSet.builder(id("start")).room(id("cross"), 1, 8, 8).size(14, 5)));
        assertEquals("its rooms could not be arranged with any of 200 test seeds; more doors, fewer rooms or a larger size can help", why);
        // Eight rooms of 7 by 7 in three by three places, which only some orders reach.
        StructureType tight = rooms.start(spec(RoomSet.builder(id("start")).room(id("corner"), 1, 4, 4).room(id("treasure"), 1, 3, 3).size(21, 5)));
        assertTrue(tight.enabled());
        assertTrue(rooms.warnings.size() == 1 && rooms.warnings.get(0).contains("could not be arranged with 140 of 200 test seeds"), rooms.warnings.toString());
        rooms.start(spec(set()));
        assertTrue(rooms.warnings.isEmpty(), rooms.warnings.toString());
    }

    @Test
    void theTypeTellsItsSizeAndNumbers() {
        StructureType type = rooms.start(spec(set()));
        assertEquals(64, type.largestSide());
        assertTrue(type.builtInParts());
        assertEquals("random rooms: test:start and 8 more to choose from, 6 to 15 in all, at most 64 by 64 and 51 high", type.contents());
        assertEquals(9, type.files().size());
        assertNull(type.tooBigForRequest());
        // Two rooms can never be wider than both together.
        assertEquals(16, rooms.start(spec(RoomSet.builder(id("start")).room(id("hall")).rooms(1, 2))).largestSide());
        // A structure of its start room alone keeps the names of its doors.
        LoadedRooms single = loaded(spec(RoomSet.builder(id("start")).room(id("hall")).rooms(1, 1)));
        assertEquals(1, single.template(5).assembly().pieces().size());
        assertEquals("loot", single.template(5).declarations().markers().get(0).name());
        assertEquals("w", single.template(5).view(Rotation.NONE).doors().get(3).name());
    }

    /** Rooms with doors of two widths, two heights and two kinds, and levels above each other up to a height that the author sets. */
    @Test
    void mixedDoorsAndAHeightGiveSoundRooms() {
        rooms.room("cross", 9, 6, 9, "n 2 1", "e 2 1-2x2", "s 2 1-1x3", "w 2 1 secret");
        rooms.room("tee", 9, 6, 9, "n 2 1-2x2", "e 2 1-1x3 secret", "s 2 1", "w 2 1-1x3");
        rooms.room("corner", 9, 6, 9, "n 2 1 secret", "e 2 1-1x3 secret", "s 2 1-2x2");
        rooms.room("start", 9, 6, 9, "n 2 1", "e 2 1-2x2", "s 2 1-1x3", "w 2 1 secret");
        LoadedRooms set = loaded(spec(RoomSet.builder(id("start")).room(id("cross"), 1, 1, 9).room(id("tee"), 1, 1, 9).room(id("corner"), 1, 1, 9).rooms(5, 12)));
        assertTrue(without("mixed doors", set) < 100);
        rooms = new RoomFiles();
        LoadedRooms low = loaded(spec(set().size(64, 12)));
        assertTrue(low.height() == 12 && without("12 high", low) < 1000);
        boolean levels = false;
        for (long seed = 0; seed < 200; seed++) {
            RoomLayout.Result r = low.layout().of(seed);
            levels |= r != null && low.assembly(r).pieces().stream().anyMatch(p -> p.y() > 0);
        }
        assertTrue(levels, "stairs lead to another level");
    }

    @Test
    void noRoomStandsInTheWayIn() {
        LoadedRooms set = loaded(spec(set()).cavePath(32).surfacePath(64));
        int beside = 0;
        for (long seed = 0; seed < 2000; seed++) {
            RoomLayout.Result r = set.layout().of(seed);
            if (r == null) {
                continue;
            }
            Box start = r.rooms.get(0).box;
            for (RoomLayout.Placed p : r.rooms) {
                // Three wide in front of the west door, and three blocks beside it.
                boolean inWay = p.box.minX() < start.minX() && p.box.maxZ() >= start.minZ() + 2 - 3 && p.box.minZ() <= start.minZ() + 4 + 3;
                assertFalse(inWay, "seed " + seed + ": " + p.box + " before " + start);
                beside += p.box.minX() < start.minX() ? 1 : 0;
            }
        }
        assertTrue(beside > 100, "rooms west of the start room, beside the way: " + beside);
    }
}
