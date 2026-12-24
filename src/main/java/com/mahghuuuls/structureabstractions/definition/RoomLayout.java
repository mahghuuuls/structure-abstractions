package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * Arranges the rooms of a set for a seed: which rooms, where and in which turn, and which doors
 * are open. It works on boxes and doors alone and reads no blocks, no land and no clock, so one
 * seed gives one arrangement on every machine. The rooms make a tree that grows from the start
 * room, so each can be reached. What it chooses for a seed must not change between versions: new
 * land would no longer continue what was planned beside it.
 */
public final class RoomLayout {

    /** A seed that gives no arrangement in so many tries has none. */
    static final int TRIES = 16;

    /** A door of a room that another room can be joined to, in one turn of the room with its lowest corner at 0 0 0. */
    private static final class Opening {
        final String name;
        final String kind;
        final Box cells;
        /** The side it lies in, as a horizontal facing index that points out of the room. */
        final int side;

        Opening(String name, String kind, Box cells, int side) {
            this.name = name;
            this.kind = kind;
            this.cells = cells;
            this.side = side;
        }

        int wide() {
            return Math.max(cells.sizeX(), cells.sizeZ());
        }

        /** Whether the two doors join when they lie against each other. */
        boolean meets(Opening other) {
            return other.side == (side + 2) % 4 && other.wide() == wide() && other.cells.sizeY() == cells.sizeY() && other.kind.equals(kind);
        }
    }

    /** A room of the set as the arrangement sees it. */
    static final class Room {
        final int weight;
        final int least;
        final int most;
        private final Box[] boxes = new Box[4];
        private final List<List<Opening>> openings = new ArrayList<>();

        Room(Template template, int weight, int least, int most) {
            this.weight = weight;
            this.least = least;
            this.most = most;
            for (Rotation turn : Rotation.values()) {
                TemplateTransform to = TemplateTransform.atOrigin(template.sizeX(), template.sizeY(), template.sizeZ(), turn);
                Box box = to.toWorld(template.bounds());
                List<Opening> own = new ArrayList<>();
                for (Door door : template.declarations().doors()) {
                    if (joins(door)) {
                        Door turned = door.moved(door.name(), to);
                        own.add(new Opening(door.name(), door.kind(), turned.cells(), turned.side(box)));
                    }
                }
                boxes[turn.ordinal()] = box;
                openings.add(own);
            }
        }

        int doors() {
            return openings.get(0).size();
        }
    }

    /** Whether the door joins rooms; one of the kind {@link Door#WAY_IN} leads outside. */
    static boolean joins(Door door) {
        return !door.kind().equals(Door.WAY_IN);
    }

    /** Whether the doors can be joined in some turn of their rooms. */
    static boolean fit(Door a, Door b) {
        return joins(a) && a.kind().equals(b.kind()) && a.cells().sizeY() == b.cells().sizeY()
                && Math.max(a.cells().sizeX(), a.cells().sizeZ()) == Math.max(b.cells().sizeX(), b.cells().sizeZ());
    }

    /** A room at its place; the first one of an arrangement is the start room. */
    static final class Placed {
        /** The place of the room in the list of the set, or -1 for the start room. */
        final int room;
        final Rotation turn;
        final Box box;
        final List<String> openDoors = new ArrayList<>();

        private Placed(int room, Rotation turn, Box box) {
            this.room = room;
            this.turn = turn;
            this.box = box;
        }
    }

    /** The rooms of a seed, their boxes together beginning at 0 0 0. */
    static final class Result {
        final List<Placed> rooms;
        /** How many tries it took. */
        final int tries;

        private Result(List<Placed> rooms, int tries) {
            this.rooms = rooms;
            this.tries = tries;
        }
    }

    private final Room start;
    private final List<Room> rooms;
    private final int leastRooms;
    private final int mostRooms;
    private final int width;
    private final int height;
    private final List<Box> keptFree;

    /**
     * @param leastRooms how many rooms there are at least, the start room included
     * @param width      the most columns along X and along Z
     * @param keptFree   boxes that no room may touch, for a start room with its lowest corner at 0 0 0
     */
    RoomLayout(Room start, List<Room> rooms, int leastRooms, int mostRooms, int width, int height, List<Box> keptFree) {
        this.start = start;
        this.rooms = rooms;
        this.width = width;
        this.height = height;
        this.keptFree = keptFree;
        long required = 1;
        long possible = 1;
        for (Room room : rooms) {
            required += room.least;
            possible += room.most;
        }
        this.leastRooms = (int) Math.max(leastRooms, required);
        this.mostRooms = (int) Math.min(mostRooms, possible);
    }

    /** The arrangement of a seed, or null when it has none. */
    @Nullable
    Result of(long seed) {
        if (leastRooms > mostRooms) {
            return null;
        }
        Random first = new Random(seed);
        for (int i = 1; i <= TRIES; i++) {
            List<Placed> found = new Try(new Random(first.nextLong())).run();
            if (found != null) {
                return new Result(found, i);
            }
        }
        return null;
    }

    /** A door of a placed room that no other room is joined to. */
    private static final class Free {
        final Placed of;
        final Opening door;

        Free(Placed of, Opening door) {
            this.of = of;
            this.door = door;
        }
    }

    private final class Try {
        private final Random random;
        private final List<Placed> placed = new ArrayList<>();
        private final int[] count = new int[rooms.size()];
        private final Deque<Free> waiting = new ArrayDeque<>();
        /** Doors no room was found for while the structure grew. */
        private final List<Free> left = new ArrayList<>();
        private Box all;

        Try(Random random) {
            this.random = random;
        }

        @Nullable
        List<Placed> run() {
            int total = leastRooms + random.nextInt(mostRooms - leastRooms + 1);
            all = start.boxes[Rotation.NONE.ordinal()];
            Placed first = new Placed(-1, Rotation.NONE, all);
            placed.add(first);
            for (Opening door : start.openings.get(Rotation.NONE.ordinal())) {
                waiting.add(new Free(first, door));
            }
            while (placed.size() + missing().size() < total && !waiting.isEmpty()) {
                Free door = waiting.poll();
                if (!grow(door, total)) {
                    left.add(door);
                }
            }
            return placeMissing() && placed.size() >= leastRooms ? atOrigin() : null;
        }

        /** The rooms still needed for the smallest numbers, by their place in the list, each as often as it is needed. */
        private List<Integer> missing() {
            List<Integer> missing = new ArrayList<>();
            for (int i = 0; i < count.length; i++) {
                for (int n = count[i]; n < rooms.get(i).least; n++) {
                    missing.add(i);
                }
            }
            return missing;
        }

        /** Joins a room to the door, the first that fits in an order drawn by weight. */
        private boolean grow(Free door, int total) {
            List<Integer> choice = new ArrayList<>();
            int weights = 0;
            for (int i = 0; i < count.length; i++) {
                if (count[i] < rooms.get(i).most) {
                    choice.add(i);
                    weights += rooms.get(i).weight;
                }
            }
            while (!choice.isEmpty()) {
                int drawn = random.nextInt(weights);
                int at = 0;
                while (drawn >= rooms.get(choice.get(at)).weight) {
                    drawn -= rooms.get(choice.get(at)).weight;
                    at++;
                }
                int room = choice.remove(at);
                weights -= rooms.get(room).weight;
                // The last door must not lead into a dead end while more rooms are needed.
                boolean last = placed.size() + 1 >= total;
                if ((last || waiting.size() + rooms.get(room).doors() > 1) && join(door, room)) {
                    return true;
                }
            }
            return false;
        }

        /** Places the rooms that are still missing at any door that is free, each offering its doors in turn. */
        private boolean placeMissing() {
            left.addAll(waiting);
            waiting.clear();
            List<Integer> missing = missing();
            Collections.shuffle(missing, random);
            while (!missing.isEmpty()) {
                if (!placeOne(missing)) {
                    return false;
                }
            }
            return true;
        }

        private boolean placeOne(List<Integer> missing) {
            for (int i = 0; i < missing.size(); i++) {
                int room = missing.get(i);
                if (missing.size() > 1 && left.size() + rooms.get(room).doors() <= 2) {
                    // A dead end at the last door would leave no place for the others.
                    continue;
                }
                for (Free door : left) {
                    if (join(door, room)) {
                        missing.remove(i);
                        left.remove(door);
                        left.addAll(waiting);
                        waiting.clear();
                        return true;
                    }
                }
            }
            return false;
        }

        /** Places the room against the door in the first of its turns and doors that fits, in a drawn order. */
        private boolean join(Free free, int number) {
            Room room = rooms.get(number);
            List<int[]> ways = new ArrayList<>();
            for (int turn = 0; turn < 4; turn++) {
                List<Opening> own = room.openings.get(turn);
                for (int d = 0; d < own.size(); d++) {
                    if (free.door.meets(own.get(d))) {
                        ways.add(new int[] {turn, d});
                    }
                }
            }
            Collections.shuffle(ways, random);
            for (int[] way : ways) {
                Opening own = room.openings.get(way[0]).get(way[1]);
                // The first cell outside the free door is where the lowest corner of the other door goes.
                int x = free.of.box.minX() + free.door.cells.minX() + (free.door.side == 3 ? 1 : free.door.side == 1 ? -1 : 0) - own.cells.minX();
                int y = free.of.box.minY() + free.door.cells.minY() - own.cells.minY();
                int z = free.of.box.minZ() + free.door.cells.minZ() + (free.door.side == 0 ? 1 : free.door.side == 2 ? -1 : 0) - own.cells.minZ();
                Box box = room.boxes[way[0]].offset(x, y, z);
                if (!fits(box)) {
                    continue;
                }
                Placed next = new Placed(number, Rotation.values()[way[0]], box);
                next.openDoors.add(own.name);
                free.of.openDoors.add(free.door.name);
                placed.add(next);
                count[number]++;
                all = all.union(box);
                for (Opening other : room.openings.get(way[0])) {
                    if (other != own) {
                        waiting.add(new Free(next, other));
                    }
                }
                return true;
            }
            return false;
        }

        private boolean fits(Box box) {
            Box with = all.union(box);
            if (with.sizeX() > width || with.sizeZ() > width || with.sizeY() > height) {
                return false;
            }
            for (Placed other : placed) {
                if (other.box.intersects(box)) {
                    return false;
                }
            }
            for (Box kept : keptFree) {
                if (kept.intersects(box)) {
                    return false;
                }
            }
            return true;
        }

        private List<Placed> atOrigin() {
            List<Placed> moved = new ArrayList<>();
            for (Placed p : placed) {
                Placed at = new Placed(p.room, p.turn, p.box.offset(-all.minX(), -all.minY(), -all.minZ()));
                at.openDoors.addAll(p.openDoors);
                moved.add(at);
            }
            return moved;
        }
    }
}
