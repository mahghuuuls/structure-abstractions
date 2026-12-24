package com.mahghuuuls.structureabstractions.definition;

import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

/**
 * A place in the outer side of a template that can be opened: a flat box of cells that is closed
 * in the file. Whoever opens it leaves its blocks out and clears its cells; every door that nobody
 * opens stays as the file has it. Immutable.
 */
public final class Door {

    /** The kind of a door that a way from outside may lead to. */
    public static final String WAY_IN = "way_in";
    /** The kind of a door that joins another room, unless its author names another. */
    public static final String ROOM = "room";

    private static final Pattern WORD = Pattern.compile("[a-z0-9_.-]{1,64}");

    private final String name;
    private final Box cells;
    private final String kind;
    /** The box of the piece it belongs to, or null for a door of a template of one file. */
    @Nullable
    private final Box piece;

    public Door(String name, Box cells, String kind) {
        this(name, cells, kind, null);
    }

    private Door(String name, Box cells, String kind, @Nullable Box piece) {
        this.name = name;
        this.cells = cells;
        this.kind = kind;
        this.piece = piece;
    }

    /** This door under a name and where the transform puts it. */
    Door moved(String as, TemplateTransform to) {
        return new Door(as, to.toWorld(cells), kind, piece == null ? null : to.toWorld(piece));
    }

    /** This door as one of a piece with this box; its side is then that of the piece, which can lie inside a larger template. */
    Door of(Box itsPiece) {
        return new Door(name, cells, kind, itsPiece);
    }

    /** Whether the text can name a door or a kind of door. */
    public static boolean validWord(String text) {
        return WORD.matcher(text).matches();
    }

    public String name() {
        return name;
    }

    /** Its cells, in template positions. */
    public Box cells() {
        return cells;
    }

    /** What it leads to: only doors of the same kind join. */
    public String kind() {
        return kind;
    }

    /**
     * The side of the template it lies in, or of its piece, as a horizontal facing index that points
     * out of there, or -1 when it lies in none or in more than one. A sound door lies in exactly one.
     */
    public int side(Box whole) {
        Box template = piece == null ? whole : piece;
        boolean flatX = cells.sizeX() == 1;
        boolean flatZ = cells.sizeZ() == 1;
        int side = -1;
        int sides = 0;
        if (flatZ && cells.maxZ() == template.maxZ()) {
            side = 0;
            sides++;
        }
        if (flatX && cells.minX() == template.minX()) {
            side = 1;
            sides++;
        }
        if (flatZ && cells.minZ() == template.minZ()) {
            side = 2;
            sides++;
        }
        if (flatX && cells.maxX() == template.maxX()) {
            side = 3;
            sides++;
        }
        return sides == 1 ? side : -1;
    }

    /**
     * The columns of a way of this inner width that runs straight out of the door, from the first
     * block outside the template or its piece on, at the height of the door's lowest cell. A sound door only.
     */
    public Box lane(Box whole, int width, int length) {
        Box template = piece == null ? whole : piece;
        int side = side(template);
        boolean alongX = side == 1 || side == 3;
        int first = alongX ? cells.minZ() : cells.minX();
        int size = alongX ? cells.sizeZ() : cells.sizeX();
        int from = first + Math.floorDiv(size - width, 2);
        int to = from + width - 1;
        int y = cells.minY();
        switch (side) {
            case 0:
                return Box.between(from, y, template.maxZ() + 1, to, y, template.maxZ() + length);
            case 1:
                return Box.between(template.minX() - length, y, from, template.minX() - 1, y, to);
            case 2:
                return Box.between(from, y, template.minZ() - length, to, y, template.minZ() - 1);
            case 3:
                return Box.between(template.maxX() + 1, y, from, template.maxX() + length, y, to);
            default:
                throw new IllegalArgumentException("door " + this + " lies in no side of " + template);
        }
    }

    /** What is wrong with where it lies in a template, or null. */
    @Nullable
    String placeProblem(Box template) {
        if (!template.contains(cells)) {
            return "is outside the template " + template;
        }
        if (cells.sizeY() < 2) {
            return "is " + cells.sizeY() + " high; a door is at least 1 wide and 2 high";
        }
        boolean westOrEast = cells.minX() == template.minX() || cells.maxX() == template.maxX();
        boolean northOrSouth = cells.minZ() == template.minZ() || cells.maxZ() == template.maxZ();
        if (westOrEast && northOrSouth) {
            return "goes across a corner of the template; a door lies in one side only, with a block beside it";
        }
        if (!westOrEast && !northOrSouth) {
            return "is inside the template; a door lies in the outer side of the template " + template + ", so capture the building without a margin there";
        }
        if (side(template) < 0) {
            return "is not flat in one outer side of the template " + template + "; a door is 1 block thick";
        }
        return null;
    }

    @Override
    public String toString() {
        return name + " " + cells + " kind " + kind;
    }
}
