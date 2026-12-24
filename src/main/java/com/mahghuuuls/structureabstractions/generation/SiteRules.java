package com.mahghuuuls.structureabstractions.generation;

import java.util.Set;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.util.ResourceLocation;

/**
 * The pure decisions of candidate planning, kept apart from world access so they can be tested
 * without a game: the biome filter, where an anchor may go, and whether ground
 * heights are even enough.
 */
final class SiteRules {

    private SiteRules() {
    }

    /**
     * Biome filter for one biome: deny lists win; each non-empty allow list must accept the biome
     * (by name, or by at least one of its types).
     *
     * @param typeNames the biome's Forge biome dictionary type names, upper case
     */
    static boolean biomeAllowed(StructureTypeSpec spec, ResourceLocation biome, Set<String> typeNames) {
        if (spec.deniedBiomes().contains(biome)) {
            return false;
        }
        for (String denied : spec.deniedBiomeTypes()) {
            if (typeNames.contains(denied.toUpperCase(java.util.Locale.ROOT))) {
                return false;
            }
        }
        if (!spec.allowedBiomes().isEmpty() && !spec.allowedBiomes().contains(biome)) {
            return false;
        }
        if (!spec.allowedBiomeTypes().isEmpty()) {
            for (String allowed : spec.allowedBiomeTypes()) {
                if (typeNames.contains(allowed.toUpperCase(java.util.Locale.ROOT))) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    /**
     * Lowest and highest anchor coordinate on one axis that keep a rotated extent inside the
     * population area of a chunk ({@link Box#populationAreaMin}, {@link Box#POPULATION_AREA_SIZE}
     * blocks wide).
     *
     * @param chunkCoord     the populating chunk's coordinate on this axis
     * @param extentMinAtOrigin the rotated extent's minimum on this axis with the anchor at 0
     * @param extentMaxAtOrigin the rotated extent's maximum on this axis with the anchor at 0
     * @return {lowest, highest}; highest is below lowest when the extent does not fit
     */
    static int[] anchorRange(int chunkCoord, int extentMinAtOrigin, int extentMaxAtOrigin) {
        int areaMin = Box.populationAreaMin(chunkCoord);
        int areaMax = areaMin + Box.POPULATION_AREA_SIZE - 1;
        return new int[] {areaMin - extentMinAtOrigin, areaMax - extentMaxAtOrigin};
    }

    /** True when the highest and lowest ground heights differ by no more than the allowed variation. */
    static boolean evenEnough(int lowest, int highest, int maxVariation) {
        return highest - lowest <= maxVariation;
    }

    /** The type's biome rules for these columns, or for the anchor column alone when the type checks only that. */
    static boolean biomesAllowed(Terrain terrain, StructureTypeSpec spec, Box columns, int anchorX, int anchorZ) {
        if (spec.biomeCheck() == StructureTypeSpec.BiomeCheck.ANCHOR) {
            return biomeAllowed(spec, terrain.biome(anchorX, anchorZ), terrain.biomeTypes(anchorX, anchorZ));
        }
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                if (!biomeAllowed(spec, terrain.biome(x, z), terrain.biomeTypes(x, z))) {
                    return false;
                }
            }
        }
        return true;
    }
}
