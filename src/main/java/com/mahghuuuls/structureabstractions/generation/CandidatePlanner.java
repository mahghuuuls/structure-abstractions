package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.ReserveResult;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

/**
 * Decides whether a structure type gets a placement, and builds it when it does: in a
 * populating chunk during world generation, or at an operator's chosen spot for a test
 * placement. Both use one rule path. The checks run in a fixed order and the first one that
 * fails is the candidate's only rejection reason: chance (generation only), dimension, size,
 * biome, new terrain, liquid, ground variation and height, foundation depth and own entrances,
 * vanilla structure pieces (with the ledger's margin rule), then the ledger's
 * reservation rules.
 * Choices that do not depend on terrain (chance, template, rotation, anchor columns) come from a
 * random source seeded by the world seed, the chunk and the type, so they are the same whatever
 * order players explore in. During generation it reads only columns inside the populating
 * chunk's population area, apart from the anchor column of an anchor-scope biome check.
 */
public final class CandidatePlanner {

    /**
     * What one evaluation found: no candidate, a test placement not attempted and why, a refusal
     * with its reason, or a reserved placement.
     */
    static final class Outcome {
        @Nullable
        final RejectionReason reason;
        @Nullable
        final Placement placement;
        @Nullable
        final Template template;
        @Nullable
        final String notAttempted;
        final Foundation foundation;
        /** What a refusal met, for the detailed log and the test-placement reply, or null. */
        @Nullable
        final String detail;

        private Outcome(RejectionReason reason, Placement placement, Template template, String notAttempted, Foundation foundation) {
            this(reason, placement, template, notAttempted, foundation, null);
        }

        private Outcome(RejectionReason reason, Placement placement, Template template, String notAttempted, Foundation foundation,
                        @Nullable String detail) {
            this.reason = reason;
            this.placement = placement;
            this.template = template;
            this.notAttempted = notAttempted;
            this.foundation = foundation;
            this.detail = detail;
        }

        static Outcome noCandidate() {
            return new Outcome(null, null, null, null, Foundation.NONE);
        }

        static Outcome notAttempted(String why) {
            return new Outcome(null, null, null, why, Foundation.NONE);
        }

        static Outcome rejected(RejectionReason reason) {
            return new Outcome(reason, null, null, null, Foundation.NONE);
        }

        static Outcome rejected(RejectionReason reason, String detail) {
            return new Outcome(reason, null, null, null, Foundation.NONE, detail);
        }

        boolean candidate() {
            return reason != null || placement != null;
        }
    }

    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final PlacementBuilder builder;
    private final NewTerrainTracker newTerrain;
    private final VanillaStructureIndex vanilla = new VanillaStructureIndex();

    public CandidatePlanner(GenerationStats stats, DiagnosticLog log, PlacementBuilder builder, NewTerrainTracker newTerrain) {
        this.stats = stats;
        this.log = log;
        this.builder = builder;
        this.newTerrain = newTerrain;
    }

    /**
     * Plans the structure type in the populating chunk and, when a placement is reserved, builds
     * it at once. Building in the same step is what keeps every write inside the population area.
     */
    public void placeIn(World world, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        Outcome outcome = evaluate(new WorldTerrain(world, newTerrain, vanilla), ledger, chunkX, chunkZ, type);
        if (outcome.placement != null) {
            builder.build(world, ledger, outcome.placement, type, outcome.template, outcome.foundation);
        }
    }

    /**
     * The vanilla structure pieces whose counted box meets the area, one line each: structure,
     * piece id, saved box and counted box. For {@code debug vanilla}.
     */
    public List<String> vanillaPiecesNear(World world, Box area) {
        List<String> lines = new ArrayList<>();
        for (VanillaStructureIndex.Piece p : vanilla.near(world, area)) {
            lines.add(p.toString());
        }
        return lines;
    }

    /** The builder this planner hands its placements to. */
    public PlacementBuilder builder() {
        return builder;
    }

    Outcome evaluate(Terrain terrain, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        // A large or underground type is planned once and built in parts, never in one step here.
        if (!type.enabled() || type.builtInParts()) {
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
        Choice choice = null;
        try {
            choice = Choice.draw(type, chunkX, chunkZ, random);
            outcome = checkAndReserve(terrain, ledger, type, choice.template, choice.rotation, choice.anchorX, choice.anchorZ, false);
        } catch (RuntimeException e) {
            // Keep the counts whole: a candidate that failed unexpectedly is counted as invalid.
            stats.rejected(RejectionReason.INVALID);
            if (choice == null) {
                log.candidateRejected(chunkX, chunkZ, type.id(), null, null, 0, 0, RejectionReason.INVALID);
            } else {
                log.candidateRejected(chunkX, chunkZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                        RejectionReason.INVALID);
            }
            stats.checkTime(System.nanoTime() - start);
            throw e;
        }
        if (outcome.reason != null) {
            stats.rejected(outcome.reason);
            log.candidateRejected(chunkX, chunkZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                    outcome.reason, outcome.detail);
        } else {
            stats.approved(terrain.dimension(), outcome.placement.id());
            log.candidateApproved(chunkX, chunkZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                    outcome.placement.id());
        }
        stats.checkTime(System.nanoTime() - start);
        return outcome;
    }

    /**
     * The terrain-independent choices of a candidate: template, rotation and anchor
     * columns, drawn from the chunk's planning source after the chance roll, before any terrain
     * is read, so they are the same whatever has generated and in whatever order.
     */
    static final class Choice {
        final Template template;
        final Rotation rotation;
        final int anchorX;
        final int anchorZ;

        private Choice(Template template, Rotation rotation, int anchorX, int anchorZ) {
            this.template = template;
            this.rotation = rotation;
            this.anchorX = anchorX;
            this.anchorZ = anchorZ;
        }

        static Choice draw(StructureType type, int chunkX, int chunkZ, Random random) {
            Template template = chooseTemplate(type, random);
            Rotation rotation = chooseRotation(type, random);
            Box extentAtOrigin = template.view(rotation).extent();
            int[] xs = SiteRules.anchorRange(chunkX, extentAtOrigin.minX(), extentAtOrigin.maxX());
            int[] zs = SiteRules.anchorRange(chunkZ, extentAtOrigin.minZ(), extentAtOrigin.maxZ());
            int anchorX = xs[1] >= xs[0] ? xs[0] + random.nextInt(xs[1] - xs[0] + 1) : 0;
            int anchorZ = zs[1] >= zs[0] ? zs[0] + random.nextInt(zs[1] - zs[0] + 1) : 0;
            return new Choice(template, rotation, anchorX, anchorZ);
        }

    }

    /**
     * Test-places a structure type with its anchor columns at the given spot. Every rule of
     * generation applies except the chance roll; the height comes from the ground as in
     * generation. A placement is recorded as a test and built at once. Statistics count world
     * generation only, so a test placement is not counted. This method never loads chunks.
     *
     * @param rotation the rotation to use, or null to draw one as generation draws it
     */
    public TestPlacement testPlace(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ,
                                   @Nullable Rotation rotation) {
        Outcome outcome = evaluateTest(new WorldTerrain(world, newTerrain, vanilla), ledger, type, anchorX, anchorZ, rotation);
        if (outcome.notAttempted != null) {
            return TestPlacement.notAttempted(outcome.notAttempted);
        }
        if (outcome.reason != null) {
            return TestPlacement.refused(outcome.reason, outcome.detail);
        }
        PlacementBuilder.Step stop = builder.build(world, ledger, outcome.placement, type, outcome.template, outcome.foundation);
        return TestPlacement.placed(outcome.placement, stop == PlacementBuilder.Step.FINISHED ? null : stop.label);
    }

    /**
     * A test placement up to its reservation. Nothing is attempted when the structure type is
     * disabled, the rotation is not allowed, or a chunk under the structure is not loaded or not
     * yet decorated by the game; these are conditions of the command, not placement rules.
     */
    Outcome evaluateTest(Terrain terrain, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation) {
        if (!type.enabled()) {
            return Outcome.notAttempted("structure type " + type.id() + " is disabled: " + String.join("; ", type.disabledReasons()));
        }
        if (type.builtInParts()) {
            return Outcome.notAttempted("structure type " + type.id() + " is " + (type.large() ? "larger than one population area" : "underground")
                    + "; it is built in parts, and test placement does not place such types");
        }
        if (rotation != null && !type.rotations().contains(rotation)) {
            return Outcome.notAttempted("rotation " + rotation.label() + " is not allowed for " + type.id() + "; allowed: "
                    + allowedRotations(type));
        }
        // Drawn the way generation draws them, from a source seeded by the world seed, the
        // anchor's chunk and the type, so the same command gives the same result. This is not
        // the choice generation would make for that spot.
        Random random = new Random(seed(terrain.seed(), anchorX >> 4, anchorZ >> 4, type.id()));
        Template template = chooseTemplate(type, random);
        Rotation chosen = chooseRotation(type, random);
        if (rotation != null) {
            chosen = rotation;
        }
        Box columns = template.view(chosen).extent().offset(anchorX, 0, anchorZ);
        // A chunk's own decoration is centred 8 to 23 blocks east and south of its corner and can
        // reach up to 31 blocks, so every chunk whose corner lies up to 31 blocks west or north of
        // the structure must already be decorated; starting 23 blocks out, rounded down to a
        // whole chunk, always includes them (sometimes one chunk more). The chunks one block
        // around the structure must be loaded, so blocks such as chests that look at their
        // neighbours load nothing.
        for (int cx = (columns.minX() - 23) >> 4; cx <= (columns.maxX() + 1) >> 4; cx++) {
            for (int cz = (columns.minZ() - 23) >> 4; cz <= (columns.maxZ() + 1) >> 4; cz++) {
                if (!terrain.isLoadedAndDecorated(cx, cz)) {
                    return Outcome.notAttempted("chunk " + cx + ", " + cz + " under or next to the structure is not loaded or not yet"
                            + " decorated; run the command near the spot");
                }
            }
        }
        return checkAndReserve(terrain, ledger, type, template, chosen, anchorX, anchorZ, true);
    }

    /**
     * Every check after the chance roll, in their fixed order, then the ledger's reservation.
     * The anchor height comes from the ground: with hillside excavation off the template's ground
     * layer sits on the highest ground of its columns, so no ground above the floor is dug out
     * and a foundation fills any gap below; with it on, the ground layer sits on the lowest
     * ground and the template's clear spaces may remove up to the allowed ground variation above
     * the floor.
     */
    private Outcome checkAndReserve(Terrain terrain, PlacementLedger ledger, StructureType type, Template template, Rotation rotation,
                                    int anchorX, int anchorZ, boolean test) {
        StructureTypeSpec spec = type.spec();
        if (!SiteRules.dimensionAllowed(spec, terrain.dimension(), terrain.hasSkyLight())) {
            return Outcome.rejected(RejectionReason.DIMENSION);
        }
        TemplateView view = template.view(rotation);
        Box extentAtOrigin = view.extent();
        // Types wider than a population area are built in parts and never reach this check; the
        // guard keeps an impossible size from being placed in one step anyway.
        if (!extentAtOrigin.fitsInPopulationArea()) {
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
                int g = terrain.groundHeight(x, z, spec.allowWater());
                if (g == Terrain.LIQUID) {
                    return Outcome.rejected(RejectionReason.LIQUID);
                }
                lowest = Math.min(lowest, g);
                highest = Math.max(highest, g);
            }
        }
        if (!SiteRules.evenEnough(lowest, highest, type.maxGroundVariation())) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }
        int anchorY = (spec.hillsideExcavation() ? lowest : highest) - template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + template.sizeY() > terrain.buildHeight()) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }
        Foundation foundation = foundation(terrain, view, anchorX, anchorY, anchorZ, type.foundationDepth());
        if (foundation == null || !ownEntrancesOpen(terrain, template, view, rotation, anchorX, anchorY, anchorZ)) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }

        Candidate candidate = new Candidate(type.id(), template.id(), terrain.dimension(), anchorX, anchorY, anchorZ, rotation,
                view.structureSpace().offset(anchorX, anchorY, anchorZ),
                view.terrainChangeSpace().offset(anchorX, anchorY, anchorZ).union(foundation.volume()),
                view.accessRoutesAt(anchorX, anchorY, anchorZ), view.accessSupport().offset(anchorX, anchorY, anchorZ),
                SpacingRule.of(spec.spacing(), spec.spacingGroup(), spec.sharesColumnsWith()), test,
                OccurrenceLimit.of(spec.occurrenceLimit(), spec.limitScope() == StructureTypeSpec.LimitScope.SAVE))
                .withBuildRecord(foundation.volume(), template.identity());
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(candidate, terrain.vanillaPieces(PlacementLedger.vanillaArea(candidate)),
                p -> p.counted);
        if (near != null) {
            return Outcome.rejected(RejectionReason.VANILLA, near.toString());
        }
        ReserveResult result = ledger.reserve(candidate);
        if (!result.reserved()) {
            return Outcome.rejected(result.reason());
        }
        return new Outcome(null, result.placement(), template, null, foundation);
    }

    /**
     * True when every cell of the template's own entrance routes will be open after building: it
     * lies in one of the template's clear spaces, the template writes a block there (a ladder, for
     * example), or it holds air now. A route that crosses ground, a plant or snow outside the
     * clear spaces would leave the finished placement's entrance blocked, so the candidate is
     * refused before anything is written.
     */
    static boolean ownEntrancesOpen(Terrain terrain, Template template, TemplateView view, Rotation rotation, int anchorX, int anchorY,
                                    int anchorZ) {
        if (view.accessRoutes().isEmpty()) {
            return true;
        }
        VolumeSet clear = view.clear().offset(anchorX, anchorY, anchorZ);
        List<Box> routes = view.accessRoutesAt(anchorX, anchorY, anchorZ);
        VolumeSet routeSpace = VolumeSet.of(routes);
        Set<Long> written = new HashSet<>();
        TemplateTransform t = template.transform(rotation, anchorX, anchorY, anchorZ);
        for (TemplateBlock b : template.blocks()) {
            int x = t.worldX(b.x(), b.z());
            int y = t.worldY(b.y());
            int z = t.worldZ(b.x(), b.z());
            if (!b.air() && routeSpace.contains(x, y, z)) {
                written.add(posKey(x, y, z));
            }
        }
        for (Box route : routes) {
            for (int x = route.minX(); x <= route.maxX(); x++) {
                for (int y = route.minY(); y <= route.maxY(); y++) {
                    for (int z = route.minZ(); z <= route.maxZ(); z++) {
                        if (!clear.contains(x, y, z) && !written.contains(posKey(x, y, z))
                                && !terrain.isAir(x, y, z)) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    /** One number per block position, for the sets above. */
    private static long posKey(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) y & 0xFFFL) << 26 | ((long) z & 0x3FFFFFFL);
    }

    /**
     * The foundation under each column of the template that stands on the ground: every position
     * from the block below the column's lowest template block down to the first ground block
     * under it. That fills the gap between a raised floor and the surface, and also air under a
     * floor sunk into the ground, such as a cave under a basement; whatever the ground rule passes
     * over there (air, liquids, plants, leaves, logs, snow) is replaced. Positions inside the
     * template's preserve or clear spaces are left as the author declared them, and a block inside
     * a clear space does not count as ground, since the builder removes it.
     *
     * @return the foundation, or null when a column has no ground within {@code depth} blocks
     *         under its lowest template block
     */
    @Nullable
    static Foundation foundation(Terrain terrain, TemplateView view, int anchorX, int anchorY, int anchorZ, int depth) {
        VolumeSet clear = view.clear().offset(anchorX, anchorY, anchorZ);
        VolumeSet keep = view.preserve().offset(anchorX, anchorY, anchorZ).union(clear);
        List<Foundation.Fill> fills = new ArrayList<>();
        for (FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            int top = anchorY + c.bottomY() - 1;
            int g = terrain.groundBelow(x, top, z, depth);
            // A block inside a clear space is removed when the placement is built, so it holds nothing up.
            while (g != Terrain.NONE && clear.contains(x, g, z)) {
                int rest = depth - (top - g) - 1;
                g = rest < 0 ? Terrain.NONE : terrain.groundBelow(x, g - 1, z, rest);
            }
            if (g == Terrain.NONE) {
                return null;
            }
            int start = Integer.MIN_VALUE;
            for (int y = g + 1; y <= top + 1; y++) {
                boolean fill = y <= top && !keep.contains(x, y, z);
                if (fill && start == Integer.MIN_VALUE) {
                    start = y;
                } else if (!fill && start != Integer.MIN_VALUE) {
                    fills.add(new Foundation.Fill(Box.between(x, start, z, x, y - 1, z), c.bottom()));
                    start = Integer.MIN_VALUE;
                }
            }
        }
        return fills.isEmpty() ? Foundation.NONE : new Foundation(fills);
    }

    private static Template chooseTemplate(StructureType type, Random random) {
        return type.templates().get(random.nextInt(type.templates().size()));
    }

    private static Rotation chooseRotation(StructureType type, Random random) {
        List<Rotation> rotations = new ArrayList<>(type.rotations());
        rotations.sort(null);
        return rotations.get(random.nextInt(rotations.size()));
    }

    private static String allowedRotations(StructureType type) {
        List<String> names = new ArrayList<>();
        for (Rotation r : Rotation.values()) {
            if (type.rotations().contains(r)) {
                names.add(r.label());
            }
        }
        return String.join(", ", names);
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
