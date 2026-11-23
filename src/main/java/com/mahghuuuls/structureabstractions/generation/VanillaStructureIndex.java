package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.MapGenStructureData;
import net.minecraft.world.storage.MapStorage;

/**
 * The vanilla structure pieces near an area, read from the records the game keeps in each world's
 * per-world storage (REQ-018). The game records every structure start within 8 chunks of a chunk
 * when that chunk generates, before any chunk near it is populated, so the starts around a
 * candidate are recorded when the planner checks it.
 * <p>
 * Each piece is returned with its counted box: where the piece can write blocks (owner decisions,
 * IMP-013). Villages and every kind of temple data (desert and jungle temples, igloos, witch
 * huts) are moved to the ground when built, so they count at every height. An igloo is built from
 * its saved corner with a random turn the game does not save, so with its basement it can reach
 * 7 columns from that corner in any direction; it counts over all of them. Ocean monuments, nether
 * fortresses and woodland mansions build pillars below their saved boxes, so they count down to
 * the bottom of the world. Mineshaft corridors lay planks one block below their saved boxes, so
 * mineshaft pieces count one block lower. Every other piece counts as saved.
 * <p>
 * Server thread only. Parsed starts are kept per record (compared by identity: the game's
 * record class has no {@code equals} of its own) and parsed again when the game replaces a
 * start's saved entry.
 */
final class VanillaStructureIndex {

    /** How far an igloo, with its basement, can reach from its saved corner, in columns (any turn). */
    static final int IGLOO_REACH = 7;

    /** The names under which the game saves its structure records. */
    static final String[] NAMES = {"Village", "Temple", "Mineshaft", "Stronghold", "Monument", "Mansion", "Fortress", "EndCity"};

    /** One vanilla piece: the structure's record name, the piece's id, its saved and counted boxes. */
    static final class Piece {
        final String structure;
        final String id;
        final Box saved;
        final Box counted;

        Piece(String structure, String id, Box saved, Box counted) {
            this.structure = structure;
            this.id = id;
            this.saved = saved;
            this.counted = counted;
        }

        @Override
        public String toString() {
            return structure + " piece " + id + " saved " + saved + " counted " + counted;
        }
    }

    /** A parsed start: the saved entry it came from, its box and its pieces. */
    private static final class Start {
        final NBTTagCompound from;
        final Box bounds;
        final List<Piece> pieces;

        Start(NBTTagCompound from, Box bounds, List<Piece> pieces) {
            this.from = from;
            this.bounds = bounds;
            this.pieces = pieces;
        }
    }

    /** Parsed starts per saved record, by the record's key for the start. */
    private final Map<Object, Map<String, Start>> parsed = new WeakHashMap<>();

    /**
     * The pieces whose counted box meets the area, from every structure record the world has.
     * Reads only the world's per-world storage; never loads chunks.
     */
    List<Piece> near(World world, Box area) {
        MapStorage storage = world.getPerWorldStorage();
        int top = world.getHeight() - 1;
        List<Piece> out = new ArrayList<>();
        for (String name : NAMES) {
            MapGenStructureData data = (MapGenStructureData) storage.getOrLoadData(MapGenStructureData.class, name);
            if (data != null) {
                out.addAll(near(data, name, data.getTagCompound(), area, top));
            }
        }
        return out;
    }

    /**
     * The pieces of one structure record whose counted box meets the area. {@code owner} keys the
     * parsed starts (the record object), {@code features} is the record's tag of starts, and
     * {@code top} the world's highest block.
     */
    List<Piece> near(Object owner, String name, NBTTagCompound features, Box area, int top) {
        Map<String, Start> starts = parsed.computeIfAbsent(owner, o -> new HashMap<>());
        List<Piece> out = new ArrayList<>();
        for (String key : features.getKeySet()) {
            NBTTagCompound tag = features.getCompoundTag(key);
            Start start = starts.get(key);
            if (start == null || start.from != tag) {
                start = parse(name, tag, top);
                starts.put(key, start);
            }
            if (start.bounds == null || !reaches(start.bounds, area)) {
                continue;
            }
            for (Piece p : start.pieces) {
                if (p.counted.intersects(area)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    /**
     * Whether any piece of a start with these saved bounds can meet the area. The start's box
     * holds every piece's saved box, so it is compared by columns only: a counted box can reach
     * higher or lower than the saved one.
     */
    private static boolean reaches(Box bounds, Box area) {
        return bounds.sharesColumnsWith(area);
    }

    private static Start parse(String name, NBTTagCompound tag, int top) {
        int[] bb = tag.getIntArray("BB");
        if (bb.length != 6) {
            // Not a start this index can read; the game saves only starts with pieces.
            return new Start(tag, null, Collections.emptyList());
        }
        NBTTagList children = tag.getTagList("Children", 10);
        List<Piece> pieces = new ArrayList<>();
        for (int i = 0; i < children.tagCount(); i++) {
            NBTTagCompound child = children.getCompoundTagAt(i);
            int[] c = child.getIntArray("BB");
            if (c.length != 6) {
                continue;
            }
            Box saved = Box.between(c[0], c[1], c[2], c[3], c[4], c[5]);
            String id = child.getString("id");
            pieces.add(new Piece(name, id, saved, counted(name, id, saved, top)));
        }
        return new Start(tag, Box.between(bb[0], bb[1], bb[2], bb[3], bb[4], bb[5]), pieces);
    }

    /** Where a piece of this structure, with this piece id, can write blocks, from its saved box. */
    static Box counted(String name, String pieceId, Box saved, int top) {
        int height = Math.max(top, saved.maxY());
        switch (name) {
            case "Temple":
                if ("Iglu".equals(pieceId)) {
                    return Box.between(saved.minX() - IGLOO_REACH, 0, saved.minZ() - IGLOO_REACH, saved.minX() + IGLOO_REACH, height,
                            saved.minZ() + IGLOO_REACH);
                }
                return Box.between(saved.minX(), 0, saved.minZ(), saved.maxX(), height, saved.maxZ());
            case "Village":
                return Box.between(saved.minX(), 0, saved.minZ(), saved.maxX(), height, saved.maxZ());
            case "Monument":
            case "Fortress":
            case "Mansion":
                return Box.between(saved.minX(), 0, saved.minZ(), saved.maxX(), saved.maxY(), saved.maxZ());
            case "Mineshaft":
                return Box.between(saved.minX(), saved.minY() - 1, saved.minZ(), saved.maxX(), saved.maxY(), saved.maxZ());
            default:
                return saved;
        }
    }
}
