package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

/**
 * What a placed template was made of, when it is not simply the file: which files, where each lies
 * and how it is turned, and which of their doors were opened. It names its files with the number
 * each had, so the same template can be made again after a restart, or a change of a file be
 * noticed. It also owns how markers, doors and creature places of several pieces are told apart: in the joined
 * template and in the saved records their names begin with the number of their piece. Immutable;
 * equal when it makes the same.
 */
public final class Assembly {

    /** Where a template's file lies. One name can exist in both. */
    public enum Source {
        /** A mod's jar. */
        JAR,
        /** The folder of pack templates. */
        PACK
    }

    /** One template file in it, at its place in the whole. */
    public static final class Piece {
        private final ResourceLocation template;
        private final Source source;
        private final long identity;
        private final List<String> openDoors;
        private final int x;
        private final int y;
        private final int z;
        private final Rotation turn;
        private final boolean stands;

        /** As the other one, for a file that is the whole template. */
        public Piece(ResourceLocation template, Source source, long identity, List<String> openDoors) {
            this(template, source, identity, openDoors, 0, 0, 0, Rotation.NONE, true);
        }

        /**
         * @param identity  the {@link Template#identity()} the file had
         * @param openDoors the names of its opened doors
         * @param x         where the lowest corner of the turned piece lies in the whole template, with y and z
         * @param turn      how the piece is turned inside the whole template
         * @param stands    whether the piece stands on the ground; no foundation is built below one that does not
         */
        public Piece(ResourceLocation template, Source source, long identity, List<String> openDoors, int x, int y, int z, Rotation turn, boolean stands) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.turn = turn;
            this.stands = stands;
            this.template = template;
            this.source = source;
            this.identity = identity;
            this.openDoors = Collections.unmodifiableList(new ArrayList<>(openDoors));
        }

        public ResourceLocation template() {
            return template;
        }

        public Source source() {
            return source;
        }

        public long identity() {
            return identity;
        }

        public List<String> openDoors() {
            return openDoors;
        }

        public int x() {
            return x;
        }

        public int y() {
            return y;
        }

        public int z() {
            return z;
        }

        public Rotation turn() {
            return turn;
        }

        public boolean stands() {
            return stands;
        }

        private boolean isWhole() {
            return x == 0 && y == 0 && z == 0 && turn == Rotation.NONE && stands;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Piece)) {
                return false;
            }
            Piece p = (Piece) o;
            return template.equals(p.template) && source == p.source && identity == p.identity && openDoors.equals(p.openDoors)
                    && x == p.x && y == p.y && z == p.z && turn == p.turn && stands == p.stands;
        }

        @Override
        public int hashCode() {
            return Objects.hash(template, source, identity, openDoors, x, y, z, turn);
        }

        @Override
        public String toString() {
            return template + (source == Source.PACK ? " (pack)" : "") + (isWhole() ? "" : " at " + x + " " + y + " " + z + " turned " + turn.degrees())
                    + (openDoors.isEmpty() ? "" : " open " + String.join(", ", openDoors));
        }
    }

    /** What the template of a file as it is was made of: nothing to tell. */
    public static final Assembly PLAIN = new Assembly(Collections.<Piece>emptyList());

    private final List<Piece> pieces;

    private Assembly(List<Piece> pieces) {
        this.pieces = pieces;
    }

    /** One template with these doors opened. */
    public static Assembly opened(Piece piece) {
        return of(Collections.singletonList(piece));
    }

    /** One template of these pieces, in this order; a piece that is alone must be the whole template. */
    public static Assembly of(List<Piece> pieces) {
        if (pieces.isEmpty() || pieces.size() == 1 && !pieces.get(0).isWhole()) {
            throw new IllegalArgumentException("not a list of pieces: " + pieces);
        }
        return new Assembly(Collections.unmodifiableList(new ArrayList<>(pieces)));
    }

    /** This list with more doors of its first piece opened, named as the joined template names them. */
    Assembly withOpenedInFirst(List<String> doors) {
        List<Piece> all = new ArrayList<>(pieces);
        Piece first = all.get(0);
        List<String> open = new ArrayList<>(first.openDoors);
        for (String door : doors) {
            open.add(pieces.size() == 1 ? door : door.substring(numbered(0, "").length()));
        }
        all.set(0, new Piece(first.template, first.source, first.identity, open, first.x, first.y, first.z, first.turn, first.stands));
        return of(all);
    }

    /** True for the template of a file as it is. */
    public boolean isPlain() {
        return pieces.isEmpty();
    }

    public List<Piece> pieces() {
        return pieces;
    }

    /** What the author calls a marker or a creature place, and the piece it lies in. */
    public static final class MarkerName {
        /** The name in the piece's own declarations. */
        public final String name;
        /** The template of the piece. */
        public final ResourceLocation piece;
        /** Where the file of the piece lies, or null for the template of a file as it is. */
        @Nullable
        public final Source source;
        /** Which of the pieces with that template it is, from 0. */
        public final int copy;

        private MarkerName(String name, ResourceLocation piece, @Nullable Source source, int copy) {
            this.name = name;
            this.piece = piece;
            this.source = source;
            this.copy = copy;
        }
    }

    /**
     * What a marker or a creature place of the placed template is to its author.
     *
     * @param saved    its name in the placed template and in the saved records
     * @param template the name of the placed template
     */
    public MarkerName markerName(String saved, ResourceLocation template) {
        Source only = pieces.size() == 1 ? pieces.get(0).source : null;
        int slash = saved.indexOf('/');
        if (pieces.size() < 2 || slash < 1) {
            return new MarkerName(saved, template, only, 0);
        }
        int number;
        try {
            number = Integer.parseInt(saved.substring(0, slash));
        } catch (NumberFormatException e) {
            return new MarkerName(saved, template, only, 0);
        }
        if (number < 1 || number > pieces.size()) {
            return new MarkerName(saved, template, only, 0);
        }
        ResourceLocation piece = pieces.get(number - 1).template;
        int copy = 0;
        for (Piece before : pieces.subList(0, number - 1)) {
            copy += before.template.equals(piece) ? 1 : 0;
        }
        return new MarkerName(saved.substring(slash + 1), piece, pieces.get(number - 1).source, copy);
    }

    /** The name of a marker, a door or a creature place of a piece in the joined template. */
    private static String numbered(int piece, String name) {
        return (piece + 1) + "/" + name;
    }

    /**
     * A number for what is written down here: the files with their numbers and places, and the opened doors.
     * It says nothing about how the blocks are joined, so a later version that joins in another
     * way still knows its placements.
     */
    public long identity() {
        Template.TextNumber text = new Template.TextNumber();
        for (Piece p : pieces) {
            text.append(p.template).append('|').append(p.source).append('|').append(p.identity).append('|').append(String.join(",", p.openDoors));
            if (!p.isWhole()) {
                text.append('|').append(p.x).append(',').append(p.y).append(',').append(p.z).append('|').append(p.turn).append('|').append(p.stands);
            }
            text.append(';');
        }
        return text.number;
    }

    /**
     * The template this describes: the blocks of the first piece, then those of the next. It has the
     * name of the first piece and its ground layer.
     *
     * @param files the template of each piece, with the identity the piece names
     */
    public Template join(Function<Piece, Template> files) {
        if (pieces.size() == 1) {
            Piece only = pieces.get(0);
            Template file = files.apply(only);
            return file.opened(open(only, file), this);
        }
        List<TemplateBlocks.Moved> blocks = new ArrayList<>();
        List<Box> structure = new ArrayList<>();
        List<Box> clear = new ArrayList<>();
        List<Box> preserve = new ArrayList<>();
        List<Box> change = new ArrayList<>();
        List<Marker> markers = new ArrayList<>();
        List<AccessVolume> access = new ArrayList<>();
        List<Door> doors = new ArrayList<>();
        List<CreaturePlace> creatures = new ArrayList<>();
        List<Box> hanging = new ArrayList<>();
        Box whole = null;
        Template first = null;
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            Template file = files.apply(piece);
            Declarations d = file.declarations();
            first = first == null ? file : first;
            TemplateTransform to = TemplateTransform.of(file.sizeX(), file.sizeY(), file.sizeZ(), piece.turn, piece.x, piece.y, piece.z);
            whole = whole == null ? to.footprint() : whole.union(to.footprint());
            if (!piece.stands) {
                hanging.add(to.footprint());
            }
            List<Door> open = open(piece, file);
            List<Box> cells = new ArrayList<>();
            for (Door door : d.doors()) {
                if (open.contains(door)) {
                    cells.add(door.cells());
                    clear.add(to.toWorld(door.cells()));
                } else if (i == 0 || RoomLayout.joins(door)) {
                    // A way from outside leads into the first piece only.
                    doors.add(door.of(file.bounds()).moved(numbered(i, door.name()), to));
                }
            }
            blocks.add(new TemplateBlocks.Moved(file.blocks(), to, cells));
            structure.addAll(to.toWorld(file.structureSpace()).boxes());
            clear.addAll(to.toWorld(d.clear()).boxes());
            preserve.addAll(to.toWorld(d.preserve()).boxes());
            change.addAll(to.toWorld(d.terrainChange()).boxes());
            for (Marker m : d.markers()) {
                markers.add(new Marker(numbered(i, m.name()), to.worldX(m.x(), m.z()), to.worldY(m.y()), to.worldZ(m.x(), m.z()), to.facing(m.facingIndex())));
            }
            for (CreaturePlace p : d.creatures()) {
                creatures.add(p.moved(numbered(i, p.name()), to));
            }
            for (AccessVolume a : d.access()) {
                access.add(new AccessVolume(to.toWorld(a.route()), to.toWorld(a.support())));
            }
        }
        if (whole.minX() != 0 || whole.minY() != 0 || whole.minZ() != 0) {
            throw new IllegalArgumentException("the pieces do not begin at 0 0 0: " + pieces);
        }
        Declarations all = new Declarations(pieces.get(0).y + first.declarations().groundLevel(), VolumeSet.of(structure), markers, access,
                VolumeSet.of(clear), VolumeSet.of(preserve), VolumeSet.of(change)).withDoors(doors).withCreatures(creatures);
        return Template.joined(first.id(), whole, TemplateBlocks.joined(blocks), all, this, hanging);
    }

    private static List<Door> open(Piece piece, Template file) {
        List<Door> open = new ArrayList<>();
        for (String name : piece.openDoors) {
            Door door = file.declarations().door(name);
            if (door == null) {
                throw new IllegalArgumentException("template " + file.id() + " has no door " + name);
            }
            open.add(door);
        }
        return open;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Assembly && pieces.equals(((Assembly) o).pieces);
    }

    @Override
    public int hashCode() {
        return pieces.hashCode();
    }

    @Override
    public String toString() {
        return pieces.toString();
    }
}
