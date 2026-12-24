package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import net.minecraft.util.ResourceLocation;

/**
 * What a placed template was made of, when it is not simply the file: which file, and which of its
 * doors were opened. It names its files with the number each had, so the same template can be made
 * again after a restart, or a change of a file be noticed. Immutable; equal when it makes the same.
 */
public final class Assembly {

    /** Where a template's file lies. One name can exist in both. */
    public enum Source {
        /** A mod's jar. */
        JAR,
        /** The folder of pack templates. */
        PACK
    }

    /** One template file in it. */
    public static final class Piece {
        private final ResourceLocation template;
        private final Source source;
        private final long identity;
        private final List<String> openDoors;

        /**
         * @param identity  the {@link Template#identity()} the file had
         * @param openDoors the names of its opened doors
         */
        public Piece(ResourceLocation template, Source source, long identity, List<String> openDoors) {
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

        @Override
        public boolean equals(Object o) {
            return o instanceof Piece && template.equals(((Piece) o).template) && source == ((Piece) o).source && identity == ((Piece) o).identity
                    && openDoors.equals(((Piece) o).openDoors);
        }

        @Override
        public int hashCode() {
            return Objects.hash(template, source, identity, openDoors);
        }

        @Override
        public String toString() {
            return template + (source == Source.PACK ? " (pack)" : "") + (openDoors.isEmpty() ? "" : " open " + String.join(", ", openDoors));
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
        return new Assembly(Collections.singletonList(piece));
    }

    /** True for the template of a file as it is. */
    public boolean isPlain() {
        return pieces.isEmpty();
    }

    public List<Piece> pieces() {
        return pieces;
    }

    /**
     * A number for what is written down here: the files with their numbers, and the opened doors.
     * It says nothing about how the blocks are joined, so a later version that joins in another
     * way still knows its placements.
     */
    public long identity() {
        Template.TextNumber text = new Template.TextNumber();
        for (Piece p : pieces) {
            text.append(p.template).append('|').append(p.source).append('|').append(p.identity).append('|').append(String.join(",", p.openDoors)).append(';');
        }
        return text.number;
    }

    /**
     * The template this describes.
     *
     * @param file the template of its piece, with the identity the piece names
     */
    public Template join(Template file) {
        Piece piece = pieces.get(0);
        List<Door> open = new ArrayList<>();
        for (String name : piece.openDoors) {
            Door door = file.declarations().door(name);
            if (door == null) {
                throw new IllegalArgumentException("template " + file.id() + " has no door " + name);
            }
            open.add(door);
        }
        return file.opened(open, this);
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
