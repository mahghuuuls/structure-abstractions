package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

import net.minecraft.util.ResourceLocation;

/**
 * A registered structure type after loading: its spec, its loaded templates, its allowed
 * rotations, and whether it is enabled. A disabled type keeps the reasons it was disabled.
 * It also owns the rules that follow from the templates' size: whether the type is large, the
 * terrain defaults for its size, and what is too big for a request. Immutable.
 */
public final class StructureType {

    /**
     * The widest a type may occupy, change or protect, in columns along X and along Z, in every
     * rotation.
     */
    public static final int MAX_SIZE = 128;

    /**
     * The most blocks one request may write. It is built in one step while the server waits, and a
     * server that waits for 60 seconds stops itself.
     */
    static final long MAX_REQUEST_BLOCKS = 600_000;

    private final ResourceLocation id;
    private final StructureTypeSpec spec;
    private final List<Template> templates;
    private final Set<Rotation> rotations;
    private final List<String> disabledReasons;
    private final int largestSide;
    private final int emptyEdge;
    /** The side that the size defaults follow: the largest, or for a bridge that of its ends. */
    private final int defaultsSide;
    @Nullable
    private final BridgeSet bridge;
    @Nullable
    private final LoadedRooms rooms;
    private final CreatureContents creatures;
    @Nullable
    private final LootRule loot;

    /**
     * Normally built by {@link DefinitionRegistry} while loading; public so tools and tests can
     * build a type from already loaded templates.
     */
    public StructureType(ResourceLocation id, StructureTypeSpec spec, List<Template> templates, Set<Rotation> rotations, List<String> disabledReasons) {
        this(id, spec, templates, null, null, rotations, disabledReasons, CreatureContents.NONE, null);
    }

    /** A type of random rooms; it has a template only for a seed. */
    StructureType(ResourceLocation id, StructureTypeSpec spec, LoadedRooms rooms, Set<Rotation> rotations) {
        this(id, spec, Collections.<Template>emptyList(), null, rooms, rotations, Collections.<String>emptyList(), CreatureContents.NONE, null);
    }

    /** A type that is a bridge; its one template is the longest one. */
    StructureType(ResourceLocation id, StructureTypeSpec spec, BridgeSet bridge, Set<Rotation> rotations) {
        this(id, spec, Collections.singletonList(bridge.longest()), bridge, null, rotations, Collections.<String>emptyList(), CreatureContents.NONE, null);
    }

    /** This type with these contents of its creature places. */
    StructureType withCreatures(CreatureContents contents) {
        return new StructureType(id, spec, templates, bridge, rooms, rotations, disabledReasons, contents, loot);
    }

    /** This type with this loot for its chests. */
    StructureType withLoot(@Nullable LootRule rule) {
        return new StructureType(id, spec, templates, bridge, rooms, rotations, disabledReasons, creatures, rule);
    }

    /** Which loot its chests get, or null when they keep what the template and the markers put there. */
    @Nullable
    public LootRule loot() {
        return loot;
    }

    private StructureType(ResourceLocation id, StructureTypeSpec spec, List<Template> templates, @Nullable BridgeSet bridge, @Nullable LoadedRooms rooms,
                          Set<Rotation> rotations, List<String> disabledReasons, CreatureContents creatures, @Nullable LootRule loot) {
        this.loot = loot;
        this.creatures = creatures;
        this.bridge = bridge;
        this.rooms = rooms;
        this.id = id;
        this.spec = spec;
        this.templates = Collections.unmodifiableList(templates);
        this.rotations = Collections.unmodifiableSet(rotations.isEmpty() ? EnumSet.noneOf(Rotation.class) : EnumSet.copyOf(rotations));
        this.disabledReasons = Collections.unmodifiableList(disabledReasons);
        this.largestSide = rooms == null ? side(this.templates) : rooms.width();
        int empty = 0;
        for (Template t : rooms == null ? this.templates : rooms.files().values()) {
            Box file = t.bounds();
            Box extent = t.extent();
            empty = Math.max(empty, Math.max(Math.max(extent.minX() - file.minX(), file.maxX() - extent.maxX()),
                    Math.max(extent.minZ() - file.minZ(), file.maxZ() - extent.maxZ())));
        }
        this.emptyEdge = empty;
        this.defaultsSide = bridge == null ? largestSide : side(Arrays.asList(bridge.first(), bridge.second()));
    }

    private static int side(List<Template> templates) {
        int side = 0;
        for (Template t : templates) {
            Box extent = t.extent();
            side = Math.max(side, Math.max(extent.sizeX(), extent.sizeZ()));
        }
        return side;
    }

    public ResourceLocation id() {
        return id;
    }

    public StructureTypeSpec spec() {
        return spec;
    }

    /** Loaded templates; empty when the type is disabled or has random rooms. For a bridge the longest one, which covers every shorter one. */
    public List<Template> templates() {
        return templates;
    }

    /** The bridge this type builds, or null when it is none. */
    @Nullable
    public BridgeSet bridge() {
        return bridge;
    }

    /** The random rooms this type builds, or null when it is no such type. */
    @Nullable
    public LoadedRooms rooms() {
        return rooms;
    }

    /** The templates as their files have them, each once: those of the type, or its pieces. */
    public List<Template> files() {
        return new ArrayList<>(sources().values());
    }

    /** As {@link #files}, by where each file lies. */
    Map<PieceFile, Template> sources() {
        if (rooms != null) {
            return rooms.files();
        }
        Map<PieceFile, Template> all = new LinkedHashMap<>();
        if (bridge != null) {
            for (int i = 0; i < bridge.files().size(); i++) {
                all.put(bridge.files().get(i), bridge.pieces().get(i));
            }
            return all;
        }
        // A template that is listed often is one object.
        for (Template t : new LinkedHashSet<>(templates)) {
            all.put(source(spec, t.id()) == Assembly.Source.PACK ? PieceFile.pack(t.id()) : PieceFile.jar(t.id()), t);
        }
        return all;
    }

    /** What arrives at the type's creature places. */
    public CreatureContents creatures() {
        return creatures;
    }

    /** The most creatures of its places that can live at the same time in one structure, riders included. */
    long mostCreatures() {
        if (rooms != null) {
            return rooms.mostOf(creatures::mostLiving);
        }
        if (bridge != null) {
            List<PieceFile> files = bridge.files();
            return creatures.mostLiving(files.get(0)) + bridge.mostMiddles() * creatures.mostLiving(files.get(1)) + creatures.mostLiving(files.get(2));
        }
        return sources().keySet().stream().mapToLong(creatures::mostLiving).max().orElse(0);
    }

    /** What the type is built from, as text for people. */
    public String contents() {
        return rooms != null ? rooms.toString() : bridge != null ? bridge.toString() : templates.size() + " template" + (templates.size() == 1 ? "" : "s");
    }

    /** The type's template with doors of it opened, or null when it has no door of one of the names. */
    @Nullable
    public Template opened(Template template, List<String> doors) {
        for (String name : doors) {
            if (template.declarations().door(name) == null) {
                return null;
            }
        }
        if (rooms != null) {
            return rooms.opened(template, doors);
        }
        return Assembly.opened(new Assembly.Piece(template.id(), source(spec, template.id()), template.identity(), doors)).join(p -> template);
    }

    /** Where the file of a template that the type lists lies; a type never lists one name in both places. */
    static Assembly.Source source(StructureTypeSpec spec, ResourceLocation template) {
        return spec.packTemplates().contains(template) ? Assembly.Source.PACK : Assembly.Source.JAR;
    }

    /** Allowed rotations in the library's rotation terms. */
    public Set<Rotation> rotations() {
        return rotations;
    }

    public boolean enabled() {
        return disabledReasons.isEmpty();
    }

    public List<String> disabledReasons() {
        return disabledReasons;
    }

    /**
     * The larger side of the widest template's extent (what it occupies, changes or protects), in
     * columns; for random rooms the most they can take, and 0 when the type is disabled.
     */
    public int largestSide() {
        return largestSide;
    }

    /** How many columns a file of the type can have beside its extent: a way out of a door begins at the edge of the file. */
    public int emptyEdge() {
        return emptyEdge;
    }

    /**
     * True when some template does not fit one population area: such a type is planned once and
     * built in parts. A quarter turn only swaps width and length, so this holds in every rotation
     * or in none.
     */
    public boolean large() {
        return largestSide > Box.POPULATION_AREA_SIZE;
    }

    /**
     * True when the type's placements are planned once and built in parts: a large type, one with a slope, or any
     * type that does not stand on the ground surface. Other types are planned and built in one step.
     */
    public boolean builtInParts() {
        return large() || slopeWidth() > 0 || spec.placementMode() != StructureTypeSpec.PlacementMode.SURFACE;
    }

    /** How many columns wide the soft slope around a placement can be; 0 for a type without one. */
    public int slopeWidth() {
        return spec.softSlope() && spec.placementMode() == StructureTypeSpec.PlacementMode.SURFACE
                ? Math.max(0, Math.min(MOST_SLOPE, maxGroundVariation() - 1)) : 0;
    }

    /** Which templates are too big for a request at every spot, with their size and the limit; null when none is. For a type of pieces, whether its smallest structure is. */
    @Nullable
    public String tooBigForRequest() {
        if (bridge != null) {
            long least = bridge.first().blocksToWrite() + bridge.middle().blocksToWrite() + bridge.second().blocksToWrite();
            return least <= MAX_REQUEST_BLOCKS ? null : String.format(Locale.ROOT, "its shortest bridge writes %,d blocks; the most for a request is %,d",
                    least, MAX_REQUEST_BLOCKS);
        }
        if (rooms != null) {
            long least = rooms.leastBlocks();
            return least <= MAX_REQUEST_BLOCKS ? null : String.format(Locale.ROOT, "its smallest structure writes %,d blocks; the most for a request is %,d",
                    least, MAX_REQUEST_BLOCKS);
        }
        List<String> found = new ArrayList<>();
        for (Template t : templates) {
            String big = tooBigForRequest(t, 0);
            if (big != null) {
                found.add(big);
            }
        }
        return found.isEmpty() ? null : String.join("; ", found);
    }

    /**
     * Why a template is too big for a request, or null.
     *
     * @param beside how many blocks the spot needs beside the template: its foundation, the fill of an island or what joins it to a ceiling
     */
    @Nullable
    public static String tooBigForRequest(Template template, long beside) {
        long blocks = template.blocksToWrite() + beside;
        return blocks <= MAX_REQUEST_BLOCKS ? null : String.format(Locale.ROOT, "template %s writes %,d blocks%s; the most for a request is %,d",
                template.id(), blocks, beside == 0 ? "" : String.format(Locale.ROOT, " here, %,d of them below or above it", beside), MAX_REQUEST_BLOCKS);
    }

    /** The ground-height variation in use: the author's value, or the default for the type's size. */
    public int maxGroundVariation() {
        return spec.maxGroundVariationSet() ? spec.maxGroundVariation() : defaultGroundVariation(defaultsSide);
    }

    /** The foundation depth in use: the author's value, or the default for the type's size. */
    public int foundationDepth() {
        return spec.foundationDepthSet() ? spec.foundationDepth()
                : spec.placementMode() == StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE ? MOUNTAIN_FOUNDATION_DEPTH : spec.placementMode() == StructureTypeSpec.PlacementMode.COAST ? COAST_FOUNDATION_DEPTH : defaultFoundationDepth(defaultsSide);
    }

    /** The widest soft slope, in columns. */
    private static final int MOST_SLOPE = 7;

    /** The lowest water depth in use for an island template: the author's value, or the template layers below its ground layer. */
    public int minWaterDepth(Template template) {
        return spec.waterDepthSet() ? spec.minWaterDepth() : Math.max(1, template.declarations().groundLevel());
    }

    /** The foundation depth of a mountain side type of any size whose author set none. */
    private static final int MOUNTAIN_FOUNDATION_DEPTH = 6;

    /** The foundation depth of a coast type of any size whose author set none: the sea floor falls away below the part between the front and the land. */
    private static final int COAST_FOUNDATION_DEPTH = 20;

    /** The default ground-height variation for a type whose larger side is {@code side} columns. */
    public static int defaultGroundVariation(int side) {
        return side <= 16 ? 2 : side <= 32 ? 4 : side <= 64 ? 6 : 8;
    }

    /** The default foundation depth for a type whose larger side is {@code side} columns. */
    public static int defaultFoundationDepth(int side) {
        return side <= 16 ? 4 : side <= 32 ? 6 : side <= 64 ? 8 : 10;
    }
}
