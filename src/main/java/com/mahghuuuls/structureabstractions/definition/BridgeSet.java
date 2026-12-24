package com.mahghuuuls.structureabstractions.definition;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

/**
 * The three pieces of a bridge type and how many middles it can have. The pieces lie in one line
 * from north to south: the first end, the middles, the second end, each south of the one before.
 * They have the same width and ground layer. Nothing about it changes; bridges it made are kept as
 * long as memory allows, because one spot is often asked more than once.
 */
public final class BridgeSet {

    /** First end, middle, second end. */
    private final List<PieceFile> files;
    private final List<Template> pieces;
    private final int mostMiddles;
    private final Template longest;
    /** The shorter bridges that were made, by their middles. */
    private final Map<Integer, SoftReference<Template>> made = new HashMap<>();

    /**
     * @param files       the files of the first end, the middle and the second end
     * @param pieces      their templates, in the same order, all of one width and ground layer
     * @param mostMiddles the most middles, at least 1
     */
    BridgeSet(List<PieceFile> files, List<Template> pieces, int mostMiddles) {
        this.files = Collections.unmodifiableList(new ArrayList<>(files));
        this.pieces = Collections.unmodifiableList(new ArrayList<>(pieces));
        this.mostMiddles = mostMiddles;
        this.longest = make(mostMiddles);
    }

    /** The files of the first end, the middle and the second end. */
    public List<PieceFile> files() {
        return files;
    }

    /** The templates of {@link #files()}. */
    public List<Template> pieces() {
        return pieces;
    }

    public Template first() {
        return pieces.get(0);
    }

    public Template middle() {
        return pieces.get(1);
    }

    public Template second() {
        return pieces.get(2);
    }

    public int mostMiddles() {
        return mostMiddles;
    }

    /** How long a bridge with so many middles is, from the outer side of one end to that of the other. */
    public int length(int middles) {
        return first().sizeZ() + middles * middle().sizeZ() + second().sizeZ();
    }

    /** The bridge with the most middles, made once. */
    public Template longest() {
        return longest;
    }

    /** The bridge with so many middles. */
    public Template template(int middles) {
        if (middles < 1 || middles > mostMiddles) {
            throw new IllegalArgumentException(middles + " middles; this bridge has 1 to " + mostMiddles);
        }
        if (middles == mostMiddles) {
            return longest;
        }
        SoftReference<Template> before = made.get(middles);
        Template template = before == null ? null : before.get();
        if (template == null) {
            template = make(middles);
            made.put(middles, new SoftReference<>(template));
        }
        return template;
    }

    private Template make(int middles) {
        List<Assembly.Piece> line = new ArrayList<>();
        int z = 0;
        for (int i = 0; i < middles + 2; i++) {
            int kind = i == 0 ? 0 : i <= middles ? 1 : 2;
            Template piece = pieces.get(kind);
            line.add(new Assembly.Piece(piece.id(), source(files.get(kind)), piece.identity(), Collections.<String>emptyList(), 0, 0, z, Rotation.NONE, kind != 1));
            z += piece.sizeZ();
        }
        return Assembly.of(line).join(p -> pieces.get(files.indexOf(file(p))));
    }

    private static PieceFile file(Assembly.Piece piece) {
        return piece.source() == Assembly.Source.PACK ? PieceFile.pack(piece.template()) : PieceFile.jar(piece.template());
    }

    static Assembly.Source source(PieceFile file) {
        return file.isPack() ? Assembly.Source.PACK : Assembly.Source.JAR;
    }

    /** The bridge, as text for people. */
    @Override
    public String toString() {
        return "bridge of " + files.get(0) + ", 1 to " + mostMiddles + " times " + files.get(1) + " and " + files.get(2) + ", " + length(1) + " to " + length(mostMiddles) + " long";
    }
}
