package com.mahghuuuls.structureabstractions.generation;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * The one answer to which template a recorded placement has and whether it is still the one it was
 * planned with. A placement that opened doors gets its template made again from the files its
 * record names, whether its type still lists them or not. Server thread only.
 */
public final class PlacedTemplates {

    /** Why a placement cannot be built on, as its record says it. */
    static final String MISSING = "missing definition";
    static final String CHANGED = "template changed";

    /** Made templates are kept for the next question up to this {@link Template#memory}, about 36 MB, and always the last one: two of 128 by 128 by 50 that are built in turn fit. */
    private static final long KEPT_MEMORY = 3_000_000;

    /** A placement's template, or why it cannot be built on. */
    public static final class Found {
        /** Its template; also there when the file of a plain placement has changed, for a look at it. */
        @Nullable
        public final Template template;
        /** Null when the placement can be built on. */
        @Nullable
        public final String reason;
        public final String detail;

        private Found(@Nullable Template template, @Nullable String reason, String detail) {
            this.template = template;
            this.reason = reason;
            this.detail = detail;
        }
    }

    private final DefinitionRegistry definitions;
    private final long keptMemory;
    /** The made templates, the one asked for last at the end. */
    private final Map<Assembly, Template> made = new LinkedHashMap<>(8, 0.75f, true);

    public PlacedTemplates(DefinitionRegistry definitions) {
        this(definitions, KEPT_MEMORY);
    }

    PlacedTemplates(DefinitionRegistry definitions, long keptMemory) {
        this.definitions = definitions;
        this.keptMemory = keptMemory;
    }

    /** The placement's structure type, or null when it is not registered. */
    @Nullable
    StructureType type(Placement p) {
        return definitions.get(p.structureType());
    }

    /** The placement's template for going on with its build. */
    public Found find(Placement p) {
        if (p.assembly().isPlain()) {
            Template template = definitions.template(p.structureType(), p.template());
            if (template == null) {
                return new Found(null, MISSING, "structure type " + p.structureType() + " or its template " + p.template() + " is not registered now");
            }
            // A record of the first release has no number.
            return p.templateIdentity() == 0L || p.templateIdentity() == template.identity() ? new Found(template, null, "")
                    : new Found(template, CHANGED, "its template " + template.id() + " is not the one it was planned with");
        }
        if (!enabled(p)) {
            return new Found(null, MISSING, "structure type " + p.structureType() + " is not registered now");
        }
        Template template = made.get(p.assembly());
        if (template == null) {
            for (Assembly.Piece piece : p.assembly().pieces()) {
                Template file = definitions.piece(piece);
                if (file == null) {
                    return new Found(null, MISSING, "its " + definitions.pieceFile(piece) + " is not there or cannot be used");
                }
                if (file.identity() != piece.identity()) {
                    return new Found(null, CHANGED, "its " + definitions.pieceFile(piece) + " is not the one it was planned with");
                }
            }
            template = p.assembly().join(definitions::piece);
            keep(p.assembly(), template);
        }
        return p.templateIdentity() == template.identity() ? new Found(template, null, "")
                : new Found(null, CHANGED, "its template " + template.id() + ", made from its files again, is not the one it was planned with");
    }

    private void keep(Assembly assembly, Template template) {
        made.put(assembly, template);
        long memory = 0;
        for (Template t : made.values()) {
            memory += t.memory();
        }
        for (Iterator<Template> eldest = made.values().iterator(); made.size() > 1 && memory > keptMemory;) {
            memory -= eldest.next().memory();
            eldest.remove();
        }
    }

    /** Names the first file a placement is made of that is not there, or null when each is there or its type is not registered. */
    @Nullable
    String missingFile(Placement p) {
        if (p.assembly().isPlain() || !enabled(p)) {
            return null;
        }
        for (Assembly.Piece piece : p.assembly().pieces()) {
            if (!definitions.hasPiece(piece)) {
                return "its " + definitions.pieceFile(piece) + " is not there";
            }
        }
        return null;
    }

    private boolean enabled(Placement p) {
        StructureType type = type(p);
        return type != null && type.enabled();
    }

    /** The placement's template for a look at it, or null when it is not there or cannot be made as it was. */
    @Nullable
    public Template template(Placement p) {
        return find(p).template;
    }

    /** The placement's template when it is still the one it was planned with, otherwise null. */
    @Nullable
    public Template same(Placement p) {
        Found found = find(p);
        return found.reason == null ? found.template : null;
    }

    /** Whether its type is enabled and every file of its template is there. Reads no file and makes no template. */
    boolean registered(Placement p) {
        if (p.assembly().isPlain()) {
            return definitions.template(p.structureType(), p.template()) != null;
        }
        return enabled(p) && p.assembly().pieces().stream().allMatch(definitions::hasPiece);
    }

    /** Forgets everything when a server run starts or has ended. */
    public void reset() {
        made.clear();
        definitions.forgetUnlisted();
    }
}
