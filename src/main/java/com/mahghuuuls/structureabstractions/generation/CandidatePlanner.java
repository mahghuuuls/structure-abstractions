package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.AccessVolume;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.ReserveResult;

import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

/**
 * Decides whether a structure type gets a placement in a populating chunk, and builds it when it
 * does. The checks run in a fixed order and the first one that fails is the candidate's only
 * rejection reason: chance, dimension, size, biome, new terrain, liquid, ground variation and
 * height, then the ledger's reservation rules. Choices that do not depend on terrain (chance,
 * template, rotation, anchor columns) come from a random source seeded by the world seed, the
 * chunk and the type, so they are the same whatever order players explore in. Reads only
 * columns inside the populating chunk's population area, apart from the anchor column of an
 * anchor-scope biome check.
 */
public final class CandidatePlanner {

    /** What one evaluation found: no candidate, a refusal with its reason, or a reserved placement. */
    static final class Outcome {
        @Nullable
        final RejectionReason reason;
        @Nullable
        final Placement placement;
        @Nullable
        final Template template;
        @Nullable
        final TemplateTransform transform;

        private Outcome(RejectionReason reason, Placement placement, Template template, TemplateTransform transform) {
            this.reason = reason;
            this.placement = placement;
            this.template = template;
            this.transform = transform;
        }

        static Outcome noCandidate() {
            return new Outcome(null, null, null, null);
        }

        static Outcome rejected(RejectionReason reason) {
            return new Outcome(reason, null, null, null);
        }

        boolean candidate() {
            return reason != null || placement != null;
        }
    }

    private final GenerationStats stats;
    private final PlacementBuilder builder;
    private final NewTerrainTracker newTerrain;

    public CandidatePlanner(GenerationStats stats, PlacementBuilder builder, NewTerrainTracker newTerrain) {
        this.stats = stats;
        this.builder = builder;
        this.newTerrain = newTerrain;
    }

    /**
     * Plans the structure type in the populating chunk and, when a placement is reserved, builds
     * it at once. Building in the same step is what keeps every write inside the population area.
     */
    public void placeIn(World world, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        Outcome outcome = evaluate(new WorldTerrain(world, newTerrain), ledger, chunkX, chunkZ, type);
        if (outcome.placement != null) {
            builder.build(world, ledger, outcome.placement, outcome.template, outcome.transform);
        }
    }

    Outcome evaluate(Terrain terrain, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        if (!type.enabled()) {
            return Outcome.noCandidate();
        }
        stats.eligibleChunk();
        Random random = new Random(seed(terrain.seed(), chunkX, chunkZ, type.id()));
        if (random.nextDouble() >= type.spec().chance()) {
            return Outcome.noCandidate();
        }
        stats.candidate();
        long start = System.nanoTime();
        Outcome outcome;
        try {
            outcome = decide(terrain, ledger, chunkX, chunkZ, type, random);
        } catch (RuntimeException e) {
            // Keep the counts whole: a candidate that failed unexpectedly is counted as invalid.
            stats.rejected(RejectionReason.INVALID);
            stats.checkTime(System.nanoTime() - start);
            throw e;
        }
        if (outcome.reason != null) {
            stats.rejected(outcome.reason);
        } else {
            stats.approved();
        }
        stats.checkTime(System.nanoTime() - start);
        return outcome;
    }

    private Outcome decide(Terrain terrain, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type, Random random) {
        StructureTypeSpec spec = type.spec();
        // Terrain-independent choices first, so they never depend on what has generated.
        Template template = type.templates().get(random.nextInt(type.templates().size()));
        List<Rotation> rotations = new ArrayList<>(type.rotations());
        rotations.sort(null);
        Rotation rotation = rotations.get(random.nextInt(rotations.size()));
        Box extentAtOrigin = template.transform(rotation, 0, 0, 0).toWorld(template.extent());
        int[] xs = SiteRules.anchorRange(chunkX, extentAtOrigin.minX(), extentAtOrigin.maxX());
        int[] zs = SiteRules.anchorRange(chunkZ, extentAtOrigin.minZ(), extentAtOrigin.maxZ());
        int anchorX = xs[1] >= xs[0] ? xs[0] + random.nextInt(xs[1] - xs[0] + 1) : 0;
        int anchorZ = zs[1] >= zs[0] ? zs[0] + random.nextInt(zs[1] - zs[0] + 1) : 0;

        if (!SiteRules.dimensionAllowed(spec, terrain.dimension(), terrain.hasSkyLight())) {
            return Outcome.rejected(RejectionReason.DIMENSION);
        }
        // Registration refuses templates wider than a population area, so this guard does not
        // trigger for a registered type; it keeps an impossible size from being placed anyway.
        if (xs[1] < xs[0] || zs[1] < zs[0]) {
            return Outcome.rejected(RejectionReason.INVALID);
        }
        Box columns = extentAtOrigin.offset(anchorX, 0, anchorZ);
        if (!biomesAllowed(terrain, spec, columns, anchorX, anchorZ)) {
            return Outcome.rejected(RejectionReason.BIOME);
        }
        if (!allNewTerrain(terrain, columns)) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN);
        }

        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int ground = terrain.groundHeight(x, z, spec.allowWater());
                if (ground == Terrain.LIQUID) {
                    return Outcome.rejected(RejectionReason.LIQUID);
                }
                lowest = Math.min(lowest, ground);
                highest = Math.max(highest, ground);
            }
        }
        if (!SiteRules.evenEnough(lowest, highest, spec.maxGroundVariation())) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }
        // The template's ground layer sits on the lowest ground block; terrain up to the allowed
        // variation above it lies inside the template's clear spaces or stays as it is.
        int anchorY = lowest - template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + template.sizeY() > terrain.buildHeight()) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }

        TemplateTransform transform = template.transform(rotation, anchorX, anchorY, anchorZ);
        List<Box> routes = new ArrayList<>();
        VolumeSet support = VolumeSet.empty();
        for (AccessVolume a : template.declarations().access()) {
            routes.add(transform.toWorld(a.route()));
            support = support.union(transform.toWorld(a.support()));
        }
        Candidate candidate = new Candidate(type.id(), template.id(), terrain.dimension(), anchorX, anchorY, anchorZ, rotation,
                transform.toWorld(template.structureSpace()), transform.toWorld(template.terrainChangeSpace()), routes, support, false);
        ReserveResult result = ledger.reserve(candidate);
        if (!result.reserved()) {
            return Outcome.rejected(result.reason());
        }
        return new Outcome(null, result.placement(), template, transform);
    }

    /**
     * Every chunk the placement occupies, changes or protects must be new terrain. The extent
     * covers all of those spaces, so the chunks under its columns are every chunk involved.
     */
    private static boolean allNewTerrain(Terrain terrain, Box columns) {
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                if (!terrain.isNewTerrain(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean biomesAllowed(Terrain terrain, StructureTypeSpec spec, Box columns, int anchorX, int anchorZ) {
        if (spec.biomeCheck() == StructureTypeSpec.BiomeCheck.ANCHOR) {
            return SiteRules.biomeAllowed(spec, terrain.biome(anchorX, anchorZ), terrain.biomeTypes(anchorX, anchorZ));
        }
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                if (!SiteRules.biomeAllowed(spec, terrain.biome(x, z), terrain.biomeTypes(x, z))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The planning seed of a chunk and structure type: the same for the same world seed, chunk and type. */
    static long seed(long worldSeed, int chunkX, int chunkZ, ResourceLocation type) {
        long h = worldSeed;
        h ^= chunkX * 341873128712L;
        h ^= chunkZ * 132897987541L;
        h ^= type.toString().hashCode() * 0x9E3779B97F4A7C15L;
        return h;
    }
}
