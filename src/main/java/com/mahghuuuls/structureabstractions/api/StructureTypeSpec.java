package com.mahghuuuls.structureabstractions.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;
import net.minecraft.util.ResourceLocation;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.Rotation;

/**
 * The templates and placement rules of one structure type, built with {@link #builder()}.
 * Values are checked when the library loads the structure type, not here: an invalid value
 * disables only that structure type, with a logged reason. Immutable.
 */
public final class StructureTypeSpec {

    /** Which columns the biome filters look at. */
    public enum BiomeCheck {
        /** Every column of the footprint must pass the biome filters. */
        FOOTPRINT,
        /** Only the anchor column must pass, for structures meant to cross biome borders. */
        ANCHOR
    }

    /** What an occurrence limit counts. */
    public enum LimitScope {
        /** All dimensions of the save together. */
        SAVE,
        /** Each dimension separately. */
        DIMENSION
    }

    /** Where a structure type's placements go. */
    public enum PlacementMode {
        /** On the ground surface, the default. */
        SURFACE,
        /** Fully below the ground surface, in solid ground, inside a range of heights. */
        UNDERGROUND,
        /** In the air, inside a range of heights, with free space between it and the land or water below. */
        SKY,
        /** In water, with its ground layer level with the surface of the sea, filled down to the sea floor. */
        ISLAND,
        /** On the floor of a cave, with rock above it, inside a range of heights. */
        CAVE_FLOOR,
        /** Hanging from the rock ceiling of a cave, inside a range of heights, with free space below it. */
        CEILING,
        /** Floating in the sea, with its ground layer level with the surface and water below its whole hull. */
        SHIP,
        /** Half in the sea and half on land, turned so that the front its templates mark faces the sea. */
        COAST,
        /** In the side of a mountain, turned so that the front its templates mark is open and its back lies in the rock. */
        MOUNTAIN_SIDE,
        /** Over a gap in the ground, made of pieces, with both ends on the ground: {@link Builder#bridge}. */
        BRIDGE
    }

    /** The depth of the sea at the front of a coast type unless it declares otherwise. */
    public static final int DEFAULT_COAST_DEPTH = 2;

    /** An occurrence limit of 0 means unlimited. */
    public static final int UNLIMITED = 0;

    /** Empty columns a structure type keeps from other placements unless it declares otherwise. */
    public static final int DEFAULT_SPACING = 32;

    /** Solid blocks an underground placement keeps on every side unless it declares otherwise. */
    public static final int DEFAULT_SHELL = 1;

    /** Solid blocks an underground placement keeps above every column unless it declares otherwise. */
    public static final int DEFAULT_COVER = 4;

    /** Free blocks a sky placement keeps between its lowest layer and what is below unless it declares otherwise. */
    public static final int DEFAULT_SKY_FREE_DISTANCE = 32;

    /** Free blocks kept between a ceiling structure and the ground or liquid below it unless a type declares otherwise. */
    public static final int DEFAULT_CEILING_FREE_DISTANCE = 4;
    /** The longest path to a cave without {@link Builder#cavePath(int)}'s own length, in blocks forward. */
    public static final int DEFAULT_CAVE_PATH = 32;
    /** The longest path to the surface without {@link Builder#surfacePath(int)}'s own length, in blocks forward. */
    public static final int DEFAULT_SURFACE_PATH = 64;
    /** The inner width and height of a way in without {@link Builder#waySize}. */
    public static final int DEFAULT_WAY_SIZE = 3;

    /** The highest water depth of an island type that sets none: every depth the world can have. */
    public static final int ANY_WATER_DEPTH = 255;

    /** The highest ground of a type that sets no heights: every height the world has. */
    private static final int HIGHEST_GROUND = 255;
    /** The longest a bridge may be unless its author says otherwise. */
    public static final int DEFAULT_BRIDGE_LENGTH = 64;

    private final List<ResourceLocation> templates;
    private final List<ResourceLocation> packTemplates;
    private final List<PieceFile> bridgePieces;
    @Nullable
    private final RoomSet randomRooms;
    private final int mostMiddles;
    private final int longestBridge;
    private final Set<Integer> allowedDimensions;
    private final Set<Integer> deniedDimensions;
    private final Set<String> allowedDimensionTypes;
    private final Set<String> deniedDimensionTypes;
    private final Set<ResourceLocation> allowedBiomes;
    private final Set<ResourceLocation> deniedBiomes;
    private final Set<String> allowedBiomeTypes;
    private final Set<String> deniedBiomeTypes;
    private final BiomeCheck biomeCheck;
    private final double chance;
    private final boolean onlyOnRequest;
    private final int spacing;
    private final String spacingGroup;
    private final Set<String> sharesColumnsWith;
    private final Set<Rotation> rotations;
    private final int occurrenceLimit;
    private final LimitScope limitScope;
    private final int maxGroundVariation;
    private final boolean maxGroundVariationSet;
    private final int foundationDepth;
    private final boolean foundationDepthSet;
    private final PlacementMode placementMode;
    private final int undergroundMinY;
    private final int undergroundMaxY;
    private final int undergroundShell;
    private final int undergroundCover;
    private final int groundMinY;
    private final int groundMaxY;
    private final int caveFloorMinY;
    private final int caveFloorMaxY;
    private final int ceilingMinY;
    private final int ceilingMaxY;
    private final int ceilingFreeDistance;
    private final int skyMinY;
    private final int skyMaxY;
    private final int skyFreeDistance;
    private final int minWaterDepth;
    private final int maxWaterDepth;
    private final boolean waterDepthSet;
    private final IBlockState islandFill;
    private final boolean islandFillSet;
    private final int longestCavePath;
    private final int longestSurfacePath;
    private final int wayWidth;
    private final int wayHeight;
    private final IBlockState wayLining;
    private final boolean hillsideExcavation;
    private final boolean softSlope;
    private final boolean allowWater;
    private final Map<String, MarkerHandler> markerHandlers;
    private final Map<String, CreatureSet> creatures;

    private StructureTypeSpec(Builder b) {
        templates = Collections.unmodifiableList(new ArrayList<>(b.templates));
        packTemplates = Collections.unmodifiableList(new ArrayList<>(b.packTemplates));
        bridgePieces = b.bridgePieces;
        randomRooms = b.randomRooms;
        mostMiddles = b.mostMiddles;
        longestBridge = b.longestBridge;
        allowedDimensions = Collections.unmodifiableSet(new LinkedHashSet<>(b.allowedDimensions));
        deniedDimensions = Collections.unmodifiableSet(new LinkedHashSet<>(b.deniedDimensions));
        allowedDimensionTypes = Collections.unmodifiableSet(new LinkedHashSet<>(b.allowedDimensionTypes));
        deniedDimensionTypes = Collections.unmodifiableSet(new LinkedHashSet<>(b.deniedDimensionTypes));
        allowedBiomes = Collections.unmodifiableSet(new LinkedHashSet<>(b.allowedBiomes));
        deniedBiomes = Collections.unmodifiableSet(new LinkedHashSet<>(b.deniedBiomes));
        allowedBiomeTypes = Collections.unmodifiableSet(new LinkedHashSet<>(b.allowedBiomeTypes));
        deniedBiomeTypes = Collections.unmodifiableSet(new LinkedHashSet<>(b.deniedBiomeTypes));
        biomeCheck = b.biomeCheck;
        chance = b.chance;
        onlyOnRequest = b.onlyOnRequest;
        spacing = b.spacing;
        spacingGroup = b.spacingGroup;
        sharesColumnsWith = Collections.unmodifiableSet(new LinkedHashSet<>(b.sharesColumnsWith));
        rotations = Collections.unmodifiableSet(b.rotations.isEmpty() ? EnumSet.noneOf(Rotation.class) : EnumSet.copyOf(b.rotations));
        occurrenceLimit = b.occurrenceLimit;
        limitScope = b.limitScope;
        maxGroundVariation = b.maxGroundVariation;
        maxGroundVariationSet = b.maxGroundVariationSet;
        foundationDepth = b.foundationDepth;
        foundationDepthSet = b.foundationDepthSet;
        placementMode = b.placementMode;
        undergroundMinY = b.undergroundMinY;
        undergroundMaxY = b.undergroundMaxY;
        undergroundShell = b.undergroundShell;
        undergroundCover = b.undergroundCover;
        groundMinY = b.groundMinY;
        groundMaxY = b.groundMaxY;
        caveFloorMinY = b.caveFloorMinY;
        caveFloorMaxY = b.caveFloorMaxY;
        ceilingMinY = b.ceilingMinY;
        ceilingMaxY = b.ceilingMaxY;
        ceilingFreeDistance = b.ceilingFreeDistance;
        skyMinY = b.skyMinY;
        skyMaxY = b.skyMaxY;
        skyFreeDistance = b.skyFreeDistance;
        minWaterDepth = b.minWaterDepth;
        maxWaterDepth = b.maxWaterDepth;
        waterDepthSet = b.waterDepthSet;
        islandFill = b.islandFill;
        islandFillSet = b.islandFillSet;
        longestCavePath = b.longestCavePath;
        longestSurfacePath = b.longestSurfacePath;
        wayWidth = b.wayWidth;
        wayHeight = b.wayHeight;
        wayLining = b.wayLining;
        hillsideExcavation = b.hillsideExcavation;
        softSlope = b.softSlope;
        allowWater = b.allowWater;
        markerHandlers = Collections.unmodifiableMap(new LinkedHashMap<>(b.markerHandlers));
        creatures = Collections.unmodifiableMap(new LinkedHashMap<>(b.creatures));
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Template resource locations, read from {@code assets/<namespace>/structures/<path>.nbt}. */
    public List<ResourceLocation> templates() {
        return templates;
    }

    /** Templates read from the pack template folder; see {@link Builder#packTemplate}. */
    public List<ResourceLocation> packTemplates() {
        return packTemplates;
    }

    /** The first end, the middle and the second end of a bridge; empty for a type that is none. See {@link Builder#bridge}. */
    public List<PieceFile> bridgePieces() {
        return bridgePieces;
    }

    /** The rooms of a type whose structures are joined from random rooms, or null. See {@link Builder#randomRooms}. */
    @Nullable
    public RoomSet randomRooms() {
        return randomRooms;
    }

    /** The most middles a bridge may have, as the author set it. */
    public int mostMiddles() {
        return mostMiddles;
    }

    /** The longest a bridge may be, both ends included, in blocks. */
    public int longestBridge() {
        return longestBridge;
    }

    public Set<Integer> allowedDimensions() {
        return allowedDimensions;
    }

    public Set<Integer> deniedDimensions() {
        return deniedDimensions;
    }

    /** Names of dimension types; see {@link Builder#allowDimensionTypes}. */
    public Set<String> allowedDimensionTypes() {
        return allowedDimensionTypes;
    }

    /** Names of dimension types; see {@link Builder#denyDimensionTypes}. */
    public Set<String> deniedDimensionTypes() {
        return deniedDimensionTypes;
    }

    public Set<ResourceLocation> allowedBiomes() {
        return allowedBiomes;
    }

    public Set<ResourceLocation> deniedBiomes() {
        return deniedBiomes;
    }

    /** Forge biome dictionary type names, such as {@code PLAINS}. */
    public Set<String> allowedBiomeTypes() {
        return allowedBiomeTypes;
    }

    public Set<String> deniedBiomeTypes() {
        return deniedBiomeTypes;
    }

    public BiomeCheck biomeCheck() {
        return biomeCheck;
    }

    /** Chance from 0 to 1 that an eligible chunk gets a candidate of this type. */
    public double chance() {
        return chance;
    }

    /** True when world generation never places this type; only a request or a test placement does. */
    public boolean onlyOnRequest() {
        return onlyOnRequest;
    }

    /** Minimum number of empty columns between this type's placements and other placements. */
    public int spacing() {
        return spacing;
    }

    /** Spacing group name, or null for none. */
    public String spacingGroup() {
        return spacingGroup;
    }

    /** Spacing groups whose placements may share columns with this type's placements. */
    public Set<String> sharesColumnsWith() {
        return sharesColumnsWith;
    }

    /** Rotations the author allows. */
    public Set<Rotation> rotations() {
        return rotations;
    }

    /** Maximum number of placements, or {@link #UNLIMITED}. */
    public int occurrenceLimit() {
        return occurrenceLimit;
    }

    public LimitScope limitScope() {
        return limitScope;
    }

    /**
     * Largest allowed difference in ground height across the footprint, in blocks, as the author
     * set it; for a ceiling type, the largest gap that is filled between its highest layer and the rock. When the author did not ({@link #maxGroundVariationSet()} false), this returns the
     * default of a type up to 16 columns wide, and the library uses the default for the type's
     * size instead, which is larger for wider types.
     */
    public int maxGroundVariation() {
        return maxGroundVariation;
    }

    /** True when the author set the ground-height variation. */
    public boolean maxGroundVariationSet() {
        return maxGroundVariationSet;
    }

    /**
     * Deepest foundation the library may build below the structure, in blocks; 0 for none. The
     * foundation fills what is under the structure's floor down to the ground (air, liquids,
     * plants, leaves, logs, snow, and sand or gravel that would fall), also a cave under a part
     * sunk into the ground. A candidate that would need a deeper one is rejected with reason
     * "terrain". As the author set it. When the author did not ({@link #foundationDepthSet()}
     * false), this returns the default of a type up to 16 columns wide, and the library uses the
     * default for the type's size instead, which is larger for wider types, or the default of its kind.
     */
    public int foundationDepth() {
        return foundationDepth;
    }

    /** True when the author set the foundation depth. */
    public boolean foundationDepthSet() {
        return foundationDepthSet;
    }

    /** Where the type's placements go; {@link PlacementMode#SURFACE} unless a method of the {@link Builder} chose another. */
    public PlacementMode placementMode() {
        return placementMode;
    }

    /** For an underground type, the lowest y its structure space may use; 0 for a surface type. */
    public int undergroundMinY() {
        return undergroundMinY;
    }

    /** For an underground type, the highest y its structure space may use; 0 for a surface type. */
    public int undergroundMaxY() {
        return undergroundMaxY;
    }

    /** For an underground type, the solid blocks kept around the structure space on every side and below it. */
    public int undergroundShell() {
        return undergroundShell;
    }

    /** For an underground type, the solid blocks kept above every column of the structure space. */
    public int undergroundCover() {
        return undergroundCover;
    }

    /** For a ground type in a dimension with a roof, the lowest y its ground may have. */
    public int groundMinY() {
        return groundMinY;
    }

    /** For a ground type in a dimension with a roof, the highest y its ground may have. */
    public int groundMaxY() {
        return groundMaxY;
    }

    /** True when the author set the heights of the ground. */
    public boolean groundHeightsSet() {
        return groundMinY != 0 || groundMaxY != HIGHEST_GROUND;
    }

    /** For a cave floor type, the lowest y the floor may have; 0 for any other type. */
    public int caveFloorMinY() {
        return caveFloorMinY;
    }

    /** For a cave floor type, the highest y the floor may have; 0 for any other type. */
    public int caveFloorMaxY() {
        return caveFloorMaxY;
    }

    /** For a ceiling type, the lowest y its structure may reach; 0 for any other type. */
    public int ceilingMinY() {
        return ceilingMinY;
    }

    /** For a ceiling type, the highest y its structure may reach; 0 for any other type. */
    public int ceilingMaxY() {
        return ceilingMaxY;
    }

    /** For a ceiling type, the free blocks between its lowest layer and the ground or liquid below. */
    public int ceilingFreeDistance() {
        return ceilingFreeDistance;
    }

    /** The longest path to a cave in blocks forward, 0 when the type asks for none. */
    public int longestCavePath() {
        return longestCavePath;
    }

    /** The longest path to the surface in blocks forward, 0 when the type asks for none. */
    public int longestSurfacePath() {
        return longestSurfacePath;
    }

    public int wayWidth() {
        return wayWidth;
    }

    public int wayHeight() {
        return wayHeight;
    }

    /** The block of a way's floor, walls and roof, or null when the rock stays as it is. */
    @Nullable
    public IBlockState wayLining() {
        return wayLining;
    }

    /** For a sky type, the lowest y the lowest layer of its template may get; 0 for any other type. */
    public int skyMinY() {
        return skyMinY;
    }

    /** For a sky type, the highest y the lowest layer of its template may get; 0 for any other type. */
    public int skyMaxY() {
        return skyMaxY;
    }

    /** For a sky type, the free blocks between the lowest layer of its template and the highest ground or liquid of each column below. */
    public int skyFreeDistance() {
        return skyFreeDistance;
    }

    /**
     * For an island or a ship, the lowest depth the water may have in every column, in blocks from the surface
     * of the sea down to the floor. When the author did not set the depths ({@link #waterDepthSet()}
     * false) this returns 1, and the library uses the number of template layers below the ground layer,
     * at least 1, for an island. A ship always has at least one block of water below its lowest layer.
     * For a coast it is the depth of the sea in the front third, {@link #DEFAULT_COAST_DEPTH} unless set.
     */
    public int minWaterDepth() {
        return minWaterDepth;
    }

    /** For an island type, the highest depth the water may have in every column. */
    public int maxWaterDepth() {
        return maxWaterDepth;
    }

    /** True when the author set the water depths. */
    public boolean waterDepthSet() {
        return waterDepthSet;
    }

    /** For an island type, the block that fills the water between the structure and the sea floor; stone unless the author sets another. */
    public IBlockState islandFill() {
        return islandFillSet ? islandFill : Blocks.STONE.getDefaultState();
    }

    /** True when the author set the fill block. */
    public boolean islandFillSet() {
        return islandFillSet;
    }

    /**
     * Whether the structure may cut into a slope. Off (the default): the template's ground layer
     * sits on the highest ground of its columns, no ground above it is removed, and a foundation
     * fills the gaps below, up to {@link #foundationDepth()}. On: the ground layer sits on the
     * lowest ground, and the template's clear spaces may remove ground above it, at most the
     * allowed ground variation.
     */
    public boolean hillsideExcavation() {
        return hillsideExcavation;
    }

    /** Whether the ground beside the structure is raised to a slope; see {@link Builder#softSlope()}. Off by default. */
    public boolean softSlope() {
        return softSlope;
    }

    /** Whether footprint columns topped with water are acceptable. Never permits lava. */
    public boolean allowWater() {
        return allowWater;
    }

    /** Marker handlers by marker name. */
    public Map<String, MarkerHandler> markerHandlers() {
        return markerHandlers;
    }

    /** What arrives at creature places, by the name of the place. */
    public Map<String, CreatureSet> creatures() {
        return creatures;
    }

    /** Collects a structure type's settings. Defaults are the library's shipped defaults. */
    public static final class Builder {

        private final List<ResourceLocation> templates = new ArrayList<>();
        private final List<ResourceLocation> packTemplates = new ArrayList<>();
        private List<PieceFile> bridgePieces = Collections.emptyList();
        @Nullable
        private RoomSet randomRooms;
        private int mostMiddles;
        private int longestBridge = DEFAULT_BRIDGE_LENGTH;
        private final Set<Integer> allowedDimensions = new LinkedHashSet<>();
        private final Set<Integer> deniedDimensions = new LinkedHashSet<>();
        private final Set<String> allowedDimensionTypes = new LinkedHashSet<>();
        private final Set<String> deniedDimensionTypes = new LinkedHashSet<>();
        private final Set<ResourceLocation> allowedBiomes = new LinkedHashSet<>();
        private final Set<ResourceLocation> deniedBiomes = new LinkedHashSet<>();
        private final Set<String> allowedBiomeTypes = new LinkedHashSet<>();
        private final Set<String> deniedBiomeTypes = new LinkedHashSet<>();
        private BiomeCheck biomeCheck = BiomeCheck.FOOTPRINT;
        private double chance;
        private boolean onlyOnRequest;
        private int spacing = DEFAULT_SPACING;
        private String spacingGroup;
        private final Set<String> sharesColumnsWith = new LinkedHashSet<>();
        private final Set<Rotation> rotations = EnumSet.allOf(Rotation.class);
        private int occurrenceLimit = UNLIMITED;
        private LimitScope limitScope = LimitScope.SAVE;
        private int maxGroundVariation = 2;
        private boolean maxGroundVariationSet;
        private int foundationDepth = 4;
        private boolean foundationDepthSet;
        private PlacementMode placementMode = PlacementMode.SURFACE;
        private int undergroundMinY;
        private int undergroundMaxY;
        private int undergroundShell = DEFAULT_SHELL;
        private int undergroundCover = DEFAULT_COVER;
        private int groundMinY;
        private int groundMaxY = HIGHEST_GROUND;
        private int caveFloorMinY;
        private int caveFloorMaxY;
        private int ceilingMinY;
        private int ceilingMaxY;
        private int ceilingFreeDistance = DEFAULT_CEILING_FREE_DISTANCE;
        private int skyMinY;
        private int skyMaxY;
        private int skyFreeDistance = DEFAULT_SKY_FREE_DISTANCE;
        private int minWaterDepth = 1;
        private int maxWaterDepth = ANY_WATER_DEPTH;
        private boolean waterDepthSet;
        private int longestCavePath;
        private int longestSurfacePath;
        private int wayWidth = DEFAULT_WAY_SIZE;
        private int wayHeight = DEFAULT_WAY_SIZE;
        private IBlockState wayLining;
        private IBlockState islandFill;
        private boolean islandFillSet;
        private boolean hillsideExcavation;
        private boolean softSlope;
        private boolean allowWater;
        private final Map<String, MarkerHandler> markerHandlers = new LinkedHashMap<>();
        private final Map<String, CreatureSet> creatures = new LinkedHashMap<>();

        private Builder() {
        }

        /** Adds a template variant; variants share the type's limits. */
        public Builder template(ResourceLocation template) {
            templates.add(template);
            return this;
        }

        /**
         * Adds a template variant whose files a pack maker provides: {@code <path>.nbt} and the
         * optional {@code <path>.sa.json} in {@code
         * config/structureabstractions/templates/<namespace>/}. They are read once, when the game
         * starts, from the config folder of that game: on a server, the server's. They are checked
         * like a template in a jar; a missing or wrong file disables the type
         * ({@link StructureAbstractionsApi#typeStatus}). A name has small letters, digits,
         * {@code _ - .} and {@code /} only, no part of it ends with a dot, and it must not be the
         * name of a {@link #template} of the same type.
         */
        public Builder packTemplate(ResourceLocation template) {
            packTemplates.add(template);
            return this;
        }

        /** As {@link #bridge(PieceFile, PieceFile, PieceFile, int)}, with three templates of a mod's jar. */
        public Builder bridge(ResourceLocation first, ResourceLocation middle, ResourceLocation second, int most) {
            return bridge(PieceFile.jar(first), PieceFile.jar(middle), PieceFile.jar(second), most);
        }

        /**
         * Makes the type a bridge: its first end, one or more copies of its middle, and its second
         * end, in a straight line. The pieces are joined from north to south as they are captured:
         * the first end is the northern one, and the south side of each piece meets the north side
         * of the next. All three need the same width from west to east and the same ground level,
         * which is the deck. A type has either templates or pieces, never both.
         * <p>
         * The first end stands on the ground where the structure is tried. The gap must begin before the
         * end of the first middle and be at least 5 wide; its ground lies 4 or more below the deck, or it
         * holds water, lava or nothing. The library then takes the fewest middles with which the second
         * end stands on the ground of the far side. The deck lies on the highest ground of both ends,
         * which may differ by {@link #maxGroundVariation}, but no row of columns below an end may lie 4 or more
         * below the deck; a foundation ({@link #foundationDepth}) fills
         * below the ends and never below a middle. The deck and 3 blocks above it must be free or in a clear
         * space, and are kept free; what lies below the middles is not. The biome lists are checked in the
         * two ends only. Hillside excavation and water settings do not apply to a bridge.
         * <p>
         * An anchor that is asked for is that of the longest bridge the type can make: a shorter one keeps
         * its first end where that of the longest would be.
         *
         * @param most the most middles; {@link #bridgeLength} can allow fewer
         */
        public Builder bridge(PieceFile first, PieceFile middle, PieceFile second, int most) {
            bridgePieces = Collections.unmodifiableList(Arrays.asList(first, middle, second));
            mostMiddles = most;
            placementMode = PlacementMode.BRIDGE;
            return this;
        }

        /** The longest the whole bridge may be, in blocks, up to 128; {@value StructureTypeSpec#DEFAULT_BRIDGE_LENGTH} unless set. */
        public Builder bridgeLength(int longest) {
            longestBridge = longest;
            return this;
        }

        /**
         * Builds each structure from random rooms: the start room of the set and more rooms of its list,
         * joined at their doors. Each room is one template, captured with its doors closed and declared
         * as usual. Two doors join when they have the same size and the same kind; the library opens both and
         * leaves every other door closed. A door of the kind {@code way_in} never joins another room; a way in
         * ({@link #cavePath}, {@link #surfacePath}) leads to one of the start room. The library turns the
         * rooms as it needs them. A room with doors at two heights leads to another level.
         * <p>
         * The structures stand underground, so set the heights with {@link #underground} too; the rock rule
         * holds around every room, not around the box of them all. What a room declares must lie inside its
         * template. The same world seed and place give the same rooms, also for a structure that is asked for,
         * while the set, its files, the type's heights and way in and the version of the library stay, and a structure that has begun keeps its rooms whatever changes later. An anchor
         * that is asked for is the lowest corner of the whole structure, whose size differs. A type has
         * either templates or pieces, never both.
         */
        public Builder randomRooms(RoomSet rooms) {
            randomRooms = rooms;
            placementMode = PlacementMode.UNDERGROUND;
            return this;
        }

        /**
         * Places the type only in the dimensions with these numbers and in those that
         * {@link #allowDimensionTypes} names. A type that names no dimension in either way is
         * placed in every dimension with sky light. A dimension without it, such as the Nether
         * and the End, gets the type only when it is named.
         */
        public Builder allowDimensions(Integer... dimensions) {
            allowedDimensions.addAll(Arrays.asList(dimensions));
            return this;
        }

        /** Keeps the type out of these dimensions, whatever the allowed ones are. */
        public Builder denyDimensions(Integer... dimensions) {
            deniedDimensions.addAll(Arrays.asList(dimensions));
            return this;
        }

        /**
         * As {@link #allowDimensions}, by the name of the dimension's type as the game registers
         * it, such as {@code the_nether}, {@code the_end} or {@code AetherI}; a pack can give the
         * dimension of a mod another number, but not another name. Capital letters count. Not
         * every placement mode works in every dimension: a mode that does not is named in the
         * log when the server starts.
         */
        public Builder allowDimensionTypes(String... names) {
            allowedDimensionTypes.addAll(Arrays.asList(names));
            return this;
        }

        /** As {@link #denyDimensions}, by the name of the dimension's type. */
        public Builder denyDimensionTypes(String... names) {
            deniedDimensionTypes.addAll(Arrays.asList(names));
            return this;
        }

        public Builder allowBiomes(ResourceLocation... biomes) {
            allowedBiomes.addAll(Arrays.asList(biomes));
            return this;
        }

        public Builder denyBiomes(ResourceLocation... biomes) {
            deniedBiomes.addAll(Arrays.asList(biomes));
            return this;
        }

        public Builder allowBiomeTypes(String... types) {
            allowedBiomeTypes.addAll(Arrays.asList(types));
            return this;
        }

        public Builder denyBiomeTypes(String... types) {
            deniedBiomeTypes.addAll(Arrays.asList(types));
            return this;
        }

        public Builder biomeCheck(BiomeCheck check) {
            biomeCheck = check;
            return this;
        }

        public Builder chance(double value) {
            chance = value;
            return this;
        }

        /**
         * World generation never places this type, whatever its chance; only a request by a mod
         * ({@link StructureAbstractionsApi#request}) or an operator's test placement does.
         */
        public Builder onlyOnRequest() {
            onlyOnRequest = true;
            return this;
        }

        public Builder spacing(int blocks) {
            spacing = blocks;
            return this;
        }

        public Builder spacingGroup(String group) {
            spacingGroup = group;
            return this;
        }

        public Builder shareColumnsWith(String... groups) {
            sharesColumnsWith.addAll(Arrays.asList(groups));
            return this;
        }

        /**
         * Replaces the allowed rotations; the default is all four. {@code NONE} places the
         * template as built, which operators see as "north"; {@code CLOCKWISE_90} is "east",
         * {@code CLOCKWISE_180} "south" and {@code COUNTERCLOCKWISE_90} "west" (where the
         * template's north side faces). So "only north" is {@code rotations(Rotation.NONE)}.
         */
        public Builder rotations(Rotation... allowed) {
            rotations.clear();
            rotations.addAll(Arrays.asList(allowed));
            return this;
        }

        /**
         * At most {@code limit} placements of this type, counted across the whole save or in each
         * dimension; 0 is unlimited, the default. All the type's templates share the limit. A slot
         * is never freed, whatever happens to the placement later; lowering a limit removes no
         * placement; test placements do not count. A limit is an upper bound, not a promise that
         * the structure appears.
         */
        public Builder occurrenceLimit(int limit, LimitScope scope) {
            occurrenceLimit = limit;
            limitScope = scope;
            return this;
        }

        /** Sets the ground-height variation; without it the library uses the default for the type's size. */
        public Builder maxGroundVariation(int blocks) {
            maxGroundVariation = blocks;
            maxGroundVariationSet = true;
            return this;
        }

        /** Sets the foundation depth; without it the library uses the default for the type's size, for a coast 20, for a mountain side 6. */
        public Builder foundationDepth(int blocks) {
            foundationDepth = blocks;
            foundationDepthSet = true;
            return this;
        }

        /**
         * Places the type underground: its structure space lies fully below the ground surface,
         * from y {@code minY} to y {@code maxY}, inside solid ground with a shell around it and a
         * cover above it that touch no air, liquid, cave or block that can fall. Each candidate
         * tries every height in the range and is never moved sideways. The range starts at y 5 or
         * above, and in a dimension with a roof, such as the Nether, the cover ends below the roof.
         * Ground-height variation, foundation, hillside excavation and water do not apply underground.
         */
        public Builder underground(int minY, int maxY) {
            placementMode = PlacementMode.UNDERGROUND;
            undergroundMinY = minY;
            undergroundMaxY = maxY;
            return this;
        }

        /** Solid blocks kept around an underground structure space on every side and below it; the default is 1. */
        public Builder undergroundShell(int blocks) {
            undergroundShell = blocks;
            return this;
        }

        /** Solid blocks kept above every column of an underground structure space; the default is 4. */
        public Builder undergroundCover(int blocks) {
            undergroundCover = blocks;
            return this;
        }

        /** As {@link #cavePath(int)}, at most {@value StructureTypeSpec#DEFAULT_CAVE_PATH} blocks long. */
        public Builder cavePath() {
            return cavePath(DEFAULT_CAVE_PATH);
        }

        /**
         * Gives an underground type a way in from a cave: a tunnel from a door of kind {@code way_in} of its
         * template ({@code doors} in the template's file of declarations) straight out through the rock to a
         * cave of at least 64 blocks of air, at most {@code longest} blocks long, 4 to 64. It is level or goes
         * one block up or down for each block forward, so a player walks it without placing or breaking a
         * block. It keeps away from water, lava and every known structure. The library takes the shortest one
         * of all doors and heights where the type fits first, and opens that door only. A place without such
         * a way is refused, so every structure of the type has one. The type needs at least one such door in
         * each template, and its largest side with the longest way outside a door may be 128 blocks.
         */
        public Builder cavePath(int longest) {
            longestCavePath = longest;
            return this;
        }

        /** As {@link #surfacePath(int)}, at most {@value StructureTypeSpec#DEFAULT_SURFACE_PATH} blocks long. */
        public Builder surfacePath() {
            return surfacePath(DEFAULT_SURFACE_PATH);
        }

        /**
         * Gives an underground type a way in from the surface, by the rules of {@link #cavePath(int)}: the
         * tunnel comes out in the open air on natural ground that is not under water, at most {@code longest}
         * blocks away, 4 to 64. With a cave path allowed too, the shorter of both is used, and the cave path when
         * they are equally long. A dimension with a roof, such as the Nether, has no surface. A tree that the
         * game grows right in front of the end later stays there.
         */
        public Builder surfacePath(int longest) {
            longestSurfacePath = longest;
            return this;
        }

        /** The inner size of a way in: 1 to 5 blocks wide and 2 to 5 high; 3 by 3 without it. */
        public Builder waySize(int width, int height) {
            wayWidth = width;
            wayHeight = height;
            return this;
        }

        /**
         * The block that a way in gets as its floor, walls and roof; without it the rock stays as it is. A
         * full solid block without saved data that does not fall.
         */
        public Builder wayLining(IBlockState block) {
            wayLining = block;
            return this;
        }

        /**
         * The heights the ground may have, from y {@code minY} to y {@code maxY}, where a ground
         * type stands in a dimension with a roof, such as the Nether; without it every height is
         * tried. The ground is natural ground there with free space above it up to the top of the
         * structure, and no lava lies in the structure or beside it. In a dimension with open sky a
         * ground type stands on the land surface and this setting has no effect.
         */
        public Builder groundHeights(int minY, int maxY) {
            groundMinY = minY;
            groundMaxY = maxY;
            return this;
        }

        /**
         * Places the type on the floor of a cave: its ground layer ({@code ground_level}) stands on
         * natural ground from y {@code minY} to y {@code maxY}, with rock above every column, so never
         * in the open. At least half of its columns are free up to the top of the structure; the
         * others may hold natural rock there, which is removed only inside the template's clear
         * spaces. No water or lava lies in the structure or beside it. Each candidate tries every
         * height in the range and is never moved sideways. Ground-height variation and foundation
         * apply as on the surface; hillside excavation and water do not. Caves of the overworld are
         * narrow: a structure larger than about 8 by 8 blocks seldom finds a place there.
         */
        public Builder caveFloor(int minY, int maxY) {
            placementMode = PlacementMode.CAVE_FLOOR;
            caveFloorMinY = minY;
            caveFloorMaxY = maxY;
            return this;
        }

        /**
         * Hangs the type from the rock ceiling of a cave, the whole structure from y {@code minY} to y
         * {@code maxY}. Every column with a block in the highest layer of the template has natural
         * rock above it, at most the ground-height variation away; the library fills that gap with the
         * column's highest block, or cobblestone when that is no plain full block. Bedrock, glowstone,
         * sand and gravel are no rock. The structure space is free, with
         * at least {@link #ceilingFreeDistance} free blocks below it and no water or lava in it or
         * beside it. Each candidate tries every height in the range and is never moved sideways.
         * Foundation, hillside excavation and water do not apply.
         */
        public Builder ceiling(int minY, int maxY) {
            placementMode = PlacementMode.CEILING;
            ceilingMinY = minY;
            ceilingMaxY = maxY;
            return this;
        }

        /** Free blocks kept between a ceiling structure and the ground or liquid below it, at least 1; the default is 4. */
        public Builder ceilingFreeDistance(int blocks) {
            ceilingFreeDistance = blocks;
            return this;
        }

        /**
         * Places the type in the air: the lowest layer of its template gets a height from y
         * {@code minY} to y {@code maxY}, with at least {@link #skyFreeDistance} free blocks between
         * that layer and the highest ground or liquid block of every column below, and the whole
         * template at or below y 255. Trees and plants do not count as ground. Each candidate tries
         * every height in the range and is never moved sideways. Nothing is written below the
         * template. Ground-height variation, foundation, hillside excavation and water do not apply
         * in the sky.
         */
        public Builder sky(int minY, int maxY) {
            placementMode = PlacementMode.SKY;
            skyMinY = minY;
            skyMaxY = maxY;
            return this;
        }

        /** Free blocks kept between a sky structure and the ground or liquid below it, at least 1; the default is 32. */
        public Builder skyFreeDistance(int blocks) {
            skyFreeDistance = blocks;
            return this;
        }

        /**
         * Places the type in the sea: its template's ground layer ({@code ground_level}) is level with the
         * top water block, y 62 in a normal world, and every column of the footprint must have open water
         * there, of a depth {@link #waterDepth} allows; ice on the sea counts as water. Under every column
         * whose lowest block lies at or below that layer, the library fills the water down to the sea
         * floor with the {@link #islandFill} block. Other columns, such as those under a pier, keep their
         * water. Template air below the surface keeps the water too, except inside a clear space.
         * Ground-height variation, foundation, hillside excavation and water do not apply to an island.
         */
        public Builder island() {
            placementMode = PlacementMode.ISLAND;
            return this;
        }

        /**
         * Lets the type float in the sea: its template's ground layer ({@code ground_level}) is its water
         * line, level with the top water block, y 62 in a normal world. Every column of the footprint must
         * have open water there, and at least one block of water below the lowest layer of the template, or
         * more with {@link #waterDepth}, of which only the lowest depth counts for a ship; ice on the sea
         * counts as water. Nothing is written below the template. Template air at or below the water line
         * keeps the water, so a dry hold needs a clear space. A ship longer or wider than 16
         * blocks is built in parts, and until a part is built its place is open sea. Redstone that changes some
         * time after it was placed (repeaters, comparators, clocks, torches that switch, buttons and plates) within
         * two blocks of such a place can make the sea flow into a clear space, and that water stays. Where the edges
         * of the parts lie differs from ship to ship. The ship does not move. Ground-height
         * variation, foundation, hillside excavation and water do not apply to a ship.
         */
        public Builder ship() {
            placementMode = PlacementMode.SHIP;
            return this;
        }

        /**
         * Lets the type stand on a coast: its front in the sea, its back on land, and its template's ground
         * layer ({@code ground_level}) level with the top water block, y 62 in a normal world. Each template
         * must mark its front ({@code declare <name> front <side>}). The library turns the structure among the
         * allowed rotations until the front faces the sea; a request keeps the rotation it asks for.
         * <p>
         * Of the front third at least 70 percent must be sea, 2 deep or as deep as {@link #waterDepth} asks, of
         * which only the lowest depth counts for a coast; one column of it must lie in a biome of the kind
         * OCEAN, so rivers and lakes do not count. Of the back third at least 70 percent must be land. No
         * ground may lie higher above the sea than {@link #maxGroundVariation}; ground above the ground layer
         * stays unless a clear space removes it. A foundation ({@link #foundationDepth}, 20 deep unless
         * set) fills below the floor, but never in the front third, where piles are the author's. The part
         * between the front and the land often stands in the sea, so a shallow foundation finds few spots.
         * The thirds are those of the whole structure with its entrance routes, so a route before the front moves
         * them. The biome lists are checked in the back third only, with {@link BiomeCheck#ANCHOR} in its middle column. Hillside excavation and
         * water settings do not apply to a coast. For rooms below the water, the note about redstone at {@link #ship} holds here too.
         */
        public Builder coast() {
            placementMode = PlacementMode.COAST;
            return this;
        }

        /**
         * Lets the type stand in the side of a mountain, as a gate or a cave dwelling: its front open, its back
         * in the rock. Each template must mark its front ({@code declare <name> front <side>}). The library
         * turns the structure among the allowed rotations until it fits; a request keeps the rotation it asks for.
         * <p>
         * The ground layer lies on the highest ground of the first three columns at the front, whose ground may
         * not lie more than 6 blocks below it. Of the back third at least 60 percent of the columns must be
         * natural rock from the floor up to 8 blocks above it. No liquid may lie in the structure's space. A
         * foundation ({@link #foundationDepth}, 6 unless set) fills below the floor.
         * <p>
         * Rock is removed in the template's clear spaces only: declare every room as one, or it stays full of
         * rock. The front columns and the back third are those of the whole structure with its entrance routes.
         * Where the mountain is lower than the structure its outer walls can be seen, so build them
         * complete. Ground variation, hillside excavation and water settings do not apply.
         */
        public Builder mountainSide() {
            placementMode = PlacementMode.MOUNTAIN_SIDE;
            return this;
        }

        /**
         * The depths the water may have under an island or a ship, in blocks from the surface of the sea down to the
         * floor, the surface block counted. Without it the lowest depth is the number of template layers
         * below the ground layer, at least 1, and there is no highest depth. With a lower lowest depth the
         * template's lower layers can replace blocks of the sea floor.
         */
        public Builder waterDepth(int min, int max) {
            minWaterDepth = min;
            maxWaterDepth = max;
            waterDepthSet = true;
            return this;
        }

        /**
         * The block that fills the water between an island and the sea floor; the default is stone. It must
         * be a full solid block without saved data of its own.
         */
        public Builder islandFill(IBlockState block) {
            islandFill = block;
            islandFillSet = true;
            return this;
        }

        /**
         * Raises the ground beside a ground-surface structure to a slope where its floor stands higher than the
         * land: one block below the floor in the first column outside, one lower in each column farther out.
         * It is at most as wide as the ground variation less 1, and at most 7 columns, so it needs a ground
         * variation of 2 or more. Where the land falls farther, a smaller step stays.
         * <p>
         * The slope is made of the blocks of the land it lies on. It only adds blocks. It leaves out liquids, ice,
         * trees, huge mushrooms, blocks that are no natural ground, and the columns of the template's entrance
         * routes, entrance supports and preserve spaces; where the ground lies deeper than the foundation
         * depth it ends. The space of the widest slope is reserved with the structure and counts for its largest
         * size of 128. The biome and the spacing are not asked for it.
         */
        public Builder softSlope() {
            softSlope = true;
            return this;
        }

        public Builder hillsideExcavation(boolean allowed) {
            hillsideExcavation = allowed;
            return this;
        }

        public Builder allowWater(boolean allowed) {
            allowWater = allowed;
            return this;
        }

        /**
         * Hands the named marker of every completed placement of this type to the handler, once per
         * placement ({@link MarkerHandler} gives the rules). Markers without a handler are skipped.
         */
        public Builder onMarker(String marker, MarkerHandler handler) {
            markerHandlers.put(marker, handler);
            return this;
        }

        /**
         * Says which creatures arrive at every creature place of this name in the templates, rooms or
         * bridge pieces of this type. Their settings files then give only the name, the position and the
         * facing of the place: creatures from both, or from neither, turn the type off. Called again
         * for the same place, the last set counts.
         */
        public Builder creatures(String place, CreatureSet set) {
            creatures.put(place, set);
            return this;
        }

        public StructureTypeSpec build() {
            return new StructureTypeSpec(this);
        }
    }
}
