package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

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
 * candidate are recorded when the planner checks it. An End city can reach farther from its start,
 * so in the End the chunks that record it are made known first ({@link TerrainPreview#knowStarts}).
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
 * For underground candidates a village or temple piece counts down to where it can really write
 * and {@link #UNDERGROUND_GAP} blocks below that, not at every height; see
 * {@link #below}. Every other piece counts for them as for a surface candidate.
 * <p>
 * Structures that other mods record in the same form count under the names from the configuration.
 * How such a piece is built is not known, so it counts at every height, and with its saved box for
 * underground candidates.
 * <p>
 * No sky candidate stands over a village, a temple, a monument, a mansion or an End city, however high it is;
 * mineshafts and strongholds do not count for it; see {@link #above}.
 * <p>
 * Server thread only. Parsed starts are kept per record (compared by identity: the game's
 * record class has no {@code equals} of its own) and parsed again when the game replaces a
 * start's saved entry.
 */
public final class VanillaStructureIndex {

    /** How far an igloo, with its basement, can reach from its saved corner, in columns (any turn). */
    static final int IGLOO_REACH = 7;

    /** Blocks kept free under a village or temple piece for an underground candidate. */
    static final int UNDERGROUND_GAP = 8;

    /** How far below its box a desert temple's hidden chamber reaches; the temple never moves from its saved height. */
    static final int DESERT_CHAMBER_DEPTH = 14;

    /** How far below its box a jungle temple writes its lower floor. */
    static final int JUNGLE_FLOOR_DEPTH = 4;

    /** How far below its floor an igloo's basement can reach: 11 ladder sections of 3 blocks and the 6-block room under them. */
    static final int IGLOO_DEPTH = 39;

    /** The game records a start when it makes a chunk within this many chunks of it. */
    static final int RECORDED = 8;

    /** The farthest an End city was found to reach from its start, in chunks, with some more: the only structure that reaches past {@link #RECORDED}. */
    static final int REACH = 14;

    /**
     * The chunks to make as a scratch chunk so that every start within {@link #REACH} chunks of the
     * columns is recorded, along one axis: each covers {@link #RECORDED} chunks on both sides.
     */
    static int[] recorders(int minChunk, int maxChunk) {
        int first = minChunk - REACH + RECORDED;
        int last = maxChunk + REACH - RECORDED;
        int step = 2 * RECORDED + 1;
        int[] out = new int[(last - first + step - 1) / step + 1];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.min(first + i * step, last);
        }
        return out;
    }

    /** The world heights the game moves village and temple pieces by: its sea level and the provider's average ground level. */
    static final class Levels {
        final int seaLevel;
        final int averageGround;

        Levels(int seaLevel, int averageGround) {
            this.seaLevel = seaLevel;
            this.averageGround = averageGround;
        }

        /** The overworld's levels on a default world. */
        static final Levels DEFAULT = new Levels(63, 64);
    }

    /** The names under which the game saves its structure records. */
    static final String[] NAMES = {"Village", "Temple", "Mineshaft", "Stronghold", "Monument", "Mansion", "Fortress", "EndCity"};

    /**
     * One vanilla piece: the structure's record name, the piece's id, its saved box, its counted
     * box for surface candidates, its box for underground candidates, which never reaches past
     * the counted one, and its box for sky candidates, null when it does not count for them.
     */
    static final class Piece {
        final String structure;
        final String id;
        final Box saved;
        final Box counted;
        final Box below;
        @Nullable
        final Box above;

        Piece(String structure, String id, Box saved, Box counted) {
            this(structure, id, saved, counted, counted, counted);
        }

        Piece(String structure, String id, Box saved, Box counted, Box below, @Nullable Box above) {
            this.structure = structure;
            this.id = id;
            this.saved = saved;
            this.counted = counted;
            this.below = below;
            this.above = above;
        }

        @Override
        public String toString() {
            return structure + " piece " + id + " saved " + saved + " counted " + counted;
        }

        /** As {@link #toString}, with the box an underground candidate meets. */
        String belowText() {
            return structure + " piece " + id + " saved " + saved + " counted underground " + below;
        }

        /** As {@link #toString}, with the box a sky candidate meets. */
        String aboveText() {
            return structure + " piece " + id + " saved " + saved + " counted in the sky " + above;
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

    private static final Set<String> GAME = new HashSet<>(Arrays.asList(NAMES));

    private final AvoidedNames others;

    public VanillaStructureIndex(AvoidedNames others) {
        this.others = others;
    }

    VanillaStructureIndex() {
        this(AvoidedNames.none());
    }

    /** Parsed starts per saved record, by the record's key for the start. */
    private final Map<Object, Map<String, Start>> parsed = new WeakHashMap<>();

    /**
     * The pieces whose box meets the area, from every structure record the world has. {@code form}
     * gives the box a piece counts with, or null when it does not count.
     * Reads the world's per-world storage, and for a name from the configuration its file; never loads chunks.
     */
    List<Piece> near(World world, Box area, Function<Piece, Box> form) {
        MapStorage storage = world.getPerWorldStorage();
        int top = world.getHeight() - 1;
        Levels levels = new Levels(world.getSeaLevel(), world.provider.getAverageGroundLevel());
        List<Piece> out = new ArrayList<>();
        for (String name : NAMES) {
            MapGenStructureData data = (MapGenStructureData) storage.getOrLoadData(MapGenStructureData.class, name);
            if (data != null) {
                out.addAll(near(data, name, data.getTagCompound(), area, form, top, levels));
            }
        }
        for (String name : others.names()) {
            MapGenStructureData data = others.record(world, name);
            if (data != null) {
                out.addAll(near(data, name, data.getTagCompound(), area, form, top, levels));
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
        return near(owner, name, features, area, p -> p.counted, top, Levels.DEFAULT);
    }

    /** {@link #near(Object, String, NBTTagCompound, Box, int)} with the form of the pieces and the world's levels for the underground boxes. */
    List<Piece> near(Object owner, String name, NBTTagCompound features, Box area, Function<Piece, Box> form, int top, Levels levels) {
        Map<String, Start> starts = parsed.computeIfAbsent(owner, o -> new HashMap<>());
        List<Piece> out = new ArrayList<>();
        for (String key : features.getKeySet()) {
            NBTTagCompound tag = features.getCompoundTag(key);
            Start start = starts.get(key);
            if (start == null || start.from != tag) {
                start = parse(name, tag, top, levels);
                starts.put(key, start);
            }
            if (start.bounds == null || !reaches(start.bounds, area)) {
                continue;
            }
            for (Piece p : start.pieces) {
                Box box = form.apply(p);
                if (box != null && box.intersects(area)) {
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

    private static Start parse(String name, NBTTagCompound tag, int top, Levels levels) {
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
            // HPos: the height the game moved a village or temple piece to, -1 while it has not built it yet.
            int moved = child.hasKey("HPos") ? child.getInteger("HPos") : -1;
            Box counted = counted(name, id, saved, top);
            pieces.add(new Piece(name, id, saved, counted, below(name, id, saved, moved, counted, levels), above(name, counted, top)));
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
            case "Stronghold":
            case "EndCity":
                return saved;
            default:
                return Box.between(saved.minX(), 0, saved.minZ(), saved.maxX(), height, saved.maxZ());
        }
    }

    /**
     * Where a piece counts for an underground candidate: a village or temple piece from
     * the lowest block it can write down to {@link #UNDERGROUND_GAP} blocks below it, up to the
     * top of its counted box, over the counted box's columns; any other piece as {@code counted}.
     * Where the game writes below its box only into air and liquid (the fill under houses and
     * temples, a witch hut's legs) it cannot reach an underground placement, whose cover is solid.
     * A piece the game has built ({@code moved} at 0 or above) is at its saved height. One it has
     * not built yet is moved to the average ground of its columns, which the game never puts below
     * the levels in {@code levels}, so it counts from the lowest it can be moved to. Village paths
     * write only from the sea level down to 2 blocks below it. A piece of an id the game does not
     * have counts at every height, as for a surface candidate.
     */
    static Box below(String name, String pieceId, Box saved, int moved, Box counted, Levels levels) {
        if (!GAME.contains(name)) {
            return saved;
        }
        Integer lowest = null;
        if ("Village".equals(name)) {
            if ("ViSR".equals(pieceId)) {
                lowest = levels.seaLevel - 2;
            } else if (VILLAGE_PIECES.contains(pieceId)) {
                // A village piece is moved so that its floor is near the average ground, which is at
                // least one below the provider's average ground level: never lower than its whole height below that.
                lowest = moved >= 0 ? saved.minY() : levels.averageGround - 1 - (saved.sizeY() - 1);
            }
        } else if ("Temple".equals(name)) {
            // A temple piece is moved so that its box starts at the average ground (the igloo one block lower).
            int base = moved >= 0 ? saved.minY() : levels.averageGround;
            switch (pieceId) {
                case "TeDP":
                    lowest = saved.minY() - DESERT_CHAMBER_DEPTH;
                    break;
                case "TeJP":
                    lowest = base - JUNGLE_FLOOR_DEPTH;
                    break;
                case "TeSH":
                    lowest = base;
                    break;
                case "Iglu":
                    lowest = (moved >= 0 ? saved.minY() : levels.averageGround - 1) - IGLOO_DEPTH;
                    break;
                default:
                    break;
            }
        }
        if (lowest == null) {
            return counted;
        }
        return Box.between(counted.minX(), Math.max(0, lowest - UNDERGROUND_GAP), counted.minZ(), counted.maxX(), counted.maxY(), counted.maxZ());
    }

    /**
     * Where a piece counts for a sky candidate: a village, temple, monument, mansion or End city piece over
     * its columns at every height, a mineshaft or stronghold nowhere (null), a fortress piece as {@code counted}.
     * A piece of another mod counts at every height.
     */
    @Nullable
    static Box above(String name, Box counted, int top) {
        switch (name) {
            case "Village":
            case "Temple":
            case "Monument":
            case "Mansion":
            case "EndCity":
                return Box.between(counted.minX(), 0, counted.minZ(), counted.maxX(), Math.max(top, counted.maxY()), counted.maxZ());
            case "Mineshaft":
            case "Stronghold":
                return null;
            case "Fortress":
                return counted;
            default:
                return Box.between(counted.minX(), 0, counted.minZ(), counted.maxX(), Math.max(top, counted.maxY()), counted.maxZ());
        }
    }

    /** The ids of the game's own village pieces other than paths. */
    private static final Set<String> VILLAGE_PIECES = new HashSet<>(Arrays.asList(
            "ViBH", "ViDF", "ViF", "ViL", "ViPH", "ViSH", "ViSmH", "ViST", "ViS", "ViStart", "ViTRH", "ViW"));
}
