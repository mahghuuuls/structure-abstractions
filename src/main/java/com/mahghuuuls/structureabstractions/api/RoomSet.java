package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The rooms of a structure that is different at every place: one start room and a list of rooms
 * that the library joins at their doors. Pass it to {@link StructureTypeSpec.Builder#randomRooms}.
 */
public final class RoomSet {

    /** The most rooms one structure may have, its start room included. */
    public static final int MOST_ROOMS = 60;
    /** The largest width unless the author sets another. */
    public static final int DEFAULT_WIDTH = 64;
    /** The largest number of a room that has no limit of its own. */
    public static final int NO_LIMIT = Integer.MAX_VALUE;

    /** One room of the list, with how often it is wanted. */
    public static final class Room {
        private final PieceFile file;
        private final int weight;
        private final int least;
        private final int most;

        private Room(PieceFile file, int weight, int least, int most) {
            this.file = file;
            this.weight = weight;
            this.least = least;
            this.most = most;
        }

        public PieceFile file() {
            return file;
        }

        /** How often it is chosen, against the weights of the other rooms that would fit. */
        public int weight() {
            return weight;
        }

        /** How many of it each structure has at least. */
        public int least() {
            return least;
        }

        /** How many of it a structure has at most, or {@link #NO_LIMIT}. */
        public int most() {
            return most;
        }
    }

    private final PieceFile start;
    private final List<Room> rooms;
    private final int leastRooms;
    private final int mostRooms;
    private final int width;
    private final int height;

    private RoomSet(Builder b) {
        start = b.start;
        rooms = Collections.unmodifiableList(new ArrayList<>(b.rooms));
        leastRooms = b.leastRooms;
        mostRooms = b.mostRooms;
        width = b.width;
        height = b.height;
    }

    /** As {@link #builder(PieceFile)}, with a template of a mod's jar. */
    public static Builder builder(ResourceLocation start) {
        return builder(PieceFile.jar(start));
    }

    /**
     * A set that grows from this room, which each structure has once. It can be in the list of rooms as well.
     */
    public static Builder builder(PieceFile start) {
        return new Builder(start);
    }

    public PieceFile start() {
        return start;
    }

    public List<Room> rooms() {
        return rooms;
    }

    /** How many rooms each structure has at least, its start room included. */
    public int leastRooms() {
        return leastRooms;
    }

    /** How many rooms a structure has at most, its start room included. */
    public int mostRooms() {
        return mostRooms;
    }

    /** The most columns a structure takes along X and along Z. */
    public int width() {
        return width;
    }

    /** The most blocks a structure is high, or 0 when only the heights of its type limit it. */
    public int height() {
        return height;
    }

    public static final class Builder {
        private final PieceFile start;
        private final List<Room> rooms = new ArrayList<>();
        private int leastRooms = 1;
        private int mostRooms = MOST_ROOMS;
        private int width = DEFAULT_WIDTH;
        private int height;

        private Builder(PieceFile start) {
            this.start = start;
        }

        /** Adds a room of weight 1 that may be missing and has no limit. */
        public Builder room(ResourceLocation room) {
            return room(room, 1, 0, NO_LIMIT);
        }

        /** As {@link #room(PieceFile, int, int, int)}, with a template of a mod's jar. */
        public Builder room(ResourceLocation room, int weight, int least, int most) {
            return room(PieceFile.jar(room), weight, least, most);
        }

        /**
         * Adds a room to the list. The order of the list counts: another order gives other structures.
         *
         * @param weight how often it is chosen against the others, 1 or more
         * @param least  how many of it each structure has at least
         * @param most   how many of it a structure has at most
         */
        public Builder room(PieceFile room, int weight, int least, int most) {
            rooms.add(new Room(room, weight, least, most));
            return this;
        }

        /** How many rooms a structure has, its start room included: 1 to {@value RoomSet#MOST_ROOMS}, which is also what it is unless set. */
        public Builder rooms(int least, int most) {
            leastRooms = least;
            mostRooms = most;
            return this;
        }

        /**
         * The largest size of a whole structure in blocks.
         *
         * @param width  the most columns along X and along Z, up to 128; {@value RoomSet#DEFAULT_WIDTH} unless set
         * @param height the most blocks in height; a structure is never higher than the heights its type is placed at; 0 for
         *               no other limit than that
         */
        public Builder size(int width, int height) {
            this.width = width;
            this.height = height;
            return this;
        }

        public RoomSet build() {
            return new RoomSet(this);
        }
    }
}
