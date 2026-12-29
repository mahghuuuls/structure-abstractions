package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.PlacementMode;

import net.minecraft.util.ResourceLocation;

/**
 * Where a structure type may be placed: the dimensions its author names or denies, and the
 * placement modes that work in a dimension. A dimension is known by its number and by the name of
 * its type. Everything about a special dimension that is not read from the world stands in the
 * table here.
 */
public final class DimensionRule {

    /** The modes that work in the dimensions that do not have them all; any other dimension has every mode. */
    private static final Map<String, Set<PlacementMode>> MODES = new HashMap<>();

    static {
        MODES.put("the_nether", EnumSet.of(PlacementMode.SURFACE, PlacementMode.UNDERGROUND, PlacementMode.CAVE_FLOOR, PlacementMode.CEILING));
        MODES.put("the_end", EnumSet.of(PlacementMode.SURFACE, PlacementMode.UNDERGROUND, PlacementMode.CAVE_FLOOR, PlacementMode.CEILING,
                PlacementMode.SKY, PlacementMode.MOUNTAIN_SIDE, PlacementMode.BRIDGE));
        // No sea.
        MODES.put("AetherI", EnumSet.complementOf(EnumSet.of(PlacementMode.ISLAND, PlacementMode.SHIP, PlacementMode.COAST)));
    }

    private DimensionRule() {
    }

    /**
     * True when the type may be placed in the dimension: it is not denied; it is named, or the
     * type names none and the dimension has sky light; and the type's mode works there.
     */
    public static boolean allows(StructureTypeSpec spec, int dimension, String dimensionType, boolean hasSkyLight) {
        if (spec.deniedDimensions().contains(dimension) || spec.deniedDimensionTypes().contains(dimensionType)) {
            return false;
        }
        boolean chosen = namesNone(spec) ? hasSkyLight
                : spec.allowedDimensions().contains(dimension) || spec.allowedDimensionTypes().contains(dimensionType);
        return chosen && works(spec, dimensionType);
    }

    private static boolean namesNone(StructureTypeSpec spec) {
        return spec.allowedDimensions().isEmpty() && spec.allowedDimensionTypes().isEmpty();
    }

    private static boolean works(StructureTypeSpec spec, String dimensionType) {
        Set<PlacementMode> modes = MODES.get(dimensionType);
        return (modes == null || modes.contains(spec.placementMode())) && !(dimensionType.equals("the_nether") && onlyFromTheSurface(spec));
    }

    /** An underground type that allows a way in from the surface and none from a cave: there is no surface below a roof. */
    private static boolean onlyFromTheSurface(StructureTypeSpec spec) {
        return spec.placementMode() == PlacementMode.UNDERGROUND && spec.longestSurfacePath() != 0 && spec.longestCavePath() == 0;
    }

    /** What an author should know about the dimensions the type names, once every dimension is registered. */
    static List<String> warnings(ResourceLocation id, StructureTypeSpec spec, DefinitionEnvironment env) {
        List<String> out = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>(spec.allowedDimensionTypes());
        names.addAll(spec.deniedDimensionTypes());
        for (String name : names) {
            if (!env.dimensionTypeExists(name)) {
                out.add("Structure type " + id + " names dimension type " + name + ", which no dimension has; the name has no effect.");
            }
        }
        out = DefinitionRegistry.firstNames(id, out);
        Set<String> without = new LinkedHashSet<>();
        for (int dimension : spec.allowedDimensions()) {
            String type = env.dimensionType(dimension);
            if (type != null && !spec.deniedDimensions().contains(dimension) && !works(spec, type)) {
                without.add(type);
            }
        }
        for (String type : spec.allowedDimensionTypes()) {
            if (env.dimensionTypeExists(type) && !works(spec, type)) {
                without.add(type);
            }
        }
        without.removeAll(spec.deniedDimensionTypes());
        for (String type : without) {
            out.add("Structure type " + id + " is " + DefinitionRegistry.where(spec.placementMode()) + (onlyFromTheSurface(spec) ? " with a way in from the surface only," : "") + " and allows dimension " + type
                    + ", where that kind of structure does not work; it is never placed there.");
        }
        return out;
    }

    /** The dimensions the type can be placed in, as text for people; "none" when no dimension is left. */
    static String describe(StructureTypeSpec spec, DefinitionEnvironment env) {
        if (namesNone(spec)) {
            return "every dimension with sky light that is not denied";
        }
        List<String> out = new ArrayList<>();
        for (int dimension : spec.allowedDimensions()) {
            String type = env.dimensionType(dimension);
            if (type == null) {
                out.add(dimension + " (not registered)");
            } else if (allows(spec, dimension, type, true)) {
                out.add(dimension + " (" + type + ")");
            }
        }
        for (String type : spec.allowedDimensionTypes()) {
            if (env.dimensionTypeExists(type) && !spec.deniedDimensionTypes().contains(type) && works(spec, type)) {
                out.add(type);
            }
        }
        return out.isEmpty() ? "none" : String.join(", ", out);
    }

    /** The numbers and names of a list of dimensions together. */
    public static List<String> listed(Set<Integer> numbers, Set<String> names) {
        List<String> out = new ArrayList<>();
        for (int n : numbers) {
            out.add(String.valueOf(n));
        }
        out.addAll(names);
        return Collections.unmodifiableList(out);
    }
}
