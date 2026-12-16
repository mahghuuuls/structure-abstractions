package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Decides whether a structure type gets a placement, and builds it when it does: in a
 * populating chunk during world generation, at an operator's chosen spot for a test
 * placement, or at the spot another mod requests ({@link RequestService}). All use one rule path. A large or underground type (see {@link #planIn}) is decided
 * once per candidate with its own fixed order and built in parts by the {@link PartBuilder}. The checks run in a fixed order and the first one that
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
     * What one evaluation found: no candidate, a test or requested placement not attempted and why,
     * a refusal with its reason, or a reserved placement.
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
        /** The chunks it needs, when nothing was attempted because one is missing; otherwise null. */
        @Nullable
        final RequiredChunks needed;

        private Outcome(RejectionReason reason, Placement placement, Template template, String notAttempted, Foundation foundation) {
            this(reason, placement, template, notAttempted, foundation, null);
        }

        private Outcome(RejectionReason reason, Placement placement, Template template, String notAttempted, Foundation foundation,
                        @Nullable String detail) {
            this(reason, placement, template, notAttempted, foundation, detail, null);
        }

        private Outcome(RejectionReason reason, Placement placement, Template template, String notAttempted, Foundation foundation,
                        @Nullable String detail, @Nullable RequiredChunks needed) {
            this.reason = reason;
            this.placement = placement;
            this.template = template;
            this.notAttempted = notAttempted;
            this.foundation = foundation;
            this.detail = detail;
            this.needed = needed;
        }

        static Outcome noCandidate() {
            return new Outcome(null, null, null, null, Foundation.NONE);
        }

        static Outcome notAttempted(String why) {
            return new Outcome(null, null, null, why, Foundation.NONE);
        }

        static Outcome notReady(RequiredChunks needed, String why) {
            return new Outcome(null, null, null, why, Foundation.NONE, null, needed);
        }

        /** What the ledger said to a candidate that passed every other rule. */
        static Outcome of(ReserveResult result, Template template, Foundation foundation) {
            if (result.reserved()) {
                return new Outcome(null, result.placement(), template, null, foundation);
            }
            return result.notSaved() != null ? notAttempted("the record of the placement cannot be saved: " + result.notSaved())
                    : rejected(result.reason());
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
    private final PartBuilder parts;
    private final NewTerrainTracker newTerrain;
    private final VisitedLand visited;
    private final TerrainPreview preview;
    private final VanillaStructureIndex vanilla = new VanillaStructureIndex();

    public CandidatePlanner(GenerationStats stats, DiagnosticLog log, PlacementBuilder builder, PartBuilder parts, NewTerrainTracker newTerrain,
                            VisitedLand visited, TerrainPreview preview) {
        this.stats = stats;
        this.log = log;
        this.builder = builder;
        this.parts = parts;
        this.newTerrain = newTerrain;
        this.visited = visited;
        this.preview = preview;
    }

    /**
     * Plans the structure type in the populating chunk and, when a placement is reserved, builds
     * it at once. Building in the same step is what keeps every write inside the population area.
     */
    public void placeIn(World world, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        Outcome outcome = evaluate(new WorldTerrain(world, newTerrain, vanilla), ledger, chunkX, chunkZ, type);
        if (outcome.placement != null) {
            builder.build(world, ledger, outcome.placement, type, outcome.template, outcome.foundation, PlacementBuilder.populationColumns(chunkX, chunkZ));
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

    /** The builder of the parts of placements built in parts. */
    public PartBuilder parts() {
        return parts;
    }

    /**
     * Decides, once each, the candidates of the large and underground types whose spaces can reach
     * the populating chunk's population area. A candidate is made by the seeded choices of one chunk,
     * with its lowest corner in that chunk's population area, so the candidates that can reach
     * this area come from this chunk and the chunks up to its size west and north of it. Each is
     * decided when the first population area it reaches populates, and recorded as decided,
     * approved or rejected. Of two such candidates that cannot both be reserved at the heights
     * their site checks find, the lower-ranked one is rejected when the higher-ranked one passes
     * its own site checks (see
     * {@link #outranking}). Nothing is written here: the {@link PartBuilder}
     * writes each part when its population area populates.
     */
    public void planIn(World world, PlacementLedger ledger, int chunkX, int chunkZ, List<StructureType> types) {
        decideIn(PlanTerrain.of(world, newTerrain, vanilla, preview), ledger, chunkX, chunkZ, types);
    }

    /** One large candidate as its chunk's seeded choices make it. */
    static final class Drawn {
        final StructureType type;
        final int originX;
        final int originZ;
        /** The chance roll: the lower, the higher the candidate ranks against a conflicting one. */
        final double roll;
        final Choice choice;
        final Box columns;
        /** Its structure space, at height 0: the spacing rule looks at columns only. */
        final VolumeSet space;
        /** The columns it is decided in: its extent, and for an underground type the shell's columns too. */
        final Box decidingColumns;

        private Drawn(StructureType type, int originX, int originZ, double roll, Choice choice) {
            this.type = type;
            this.originX = originX;
            this.originZ = originZ;
            this.roll = roll;
            this.choice = choice;
            TemplateView view = choice.template.view(choice.rotation);
            this.columns = view.extent().offset(choice.anchorX, 0, choice.anchorZ);
            this.space = view.structureSpace().offset(choice.anchorX, 0, choice.anchorZ);
            // It is decided where these first meet a populating area, and they must all be new terrain.
            this.decidingColumns = NeededChunks.columns(type, view, choice.anchorX, choice.anchorZ);
        }

        /** True when this candidate ranks above the other: the lower roll, then the type id, then the chunk. */
        boolean outranks(Drawn other) {
            if (roll != other.roll) {
                return roll < other.roll;
            }
            int byType = type.id().toString().compareTo(other.type.id().toString());
            if (byType != 0) {
                return byType < 0;
            }
            return originX != other.originX ? originX < other.originX : originZ < other.originZ;
        }

        /** The candidate of the type and chunk, or null when the chance roll gives none. */
        @Nullable
        static Drawn of(long worldSeed, StructureType type, int chunkX, int chunkZ) {
            Random random = new Random(seed(worldSeed, chunkX, chunkZ, type.id()));
            double roll = random.nextDouble();
            if (roll >= type.spec().chance()) {
                return null;
            }
            return new Drawn(type, chunkX, chunkZ, roll, Choice.drawPlanned(type, chunkX, chunkZ, random));
        }
    }

    /** The spacing rule of a type's placements. */
    private static SpacingRule spacingRule(StructureTypeSpec spec) {
        return SpacingRule.of(spec.spacing(), spec.spacingGroup(), spec.sharesColumnsWith());
    }

    /** The candidates decided in this call, in the order they were decided. */
    List<Outcome> decideIn(PlanTerrain terrain, PlacementLedger ledger, int areaX, int areaZ, List<StructureType> types) {
        List<Outcome> outcomes = new ArrayList<>();
        List<StructureType> large = new ArrayList<>();
        for (StructureType type : types) {
            if (type.enabled() && type.builtInParts()) {
                large.add(type);
            }
        }
        int areaMinX = Box.populationAreaMin(areaX);
        int areaMinZ = Box.populationAreaMin(areaZ);
        Box area = Box.between(areaMinX, 0, areaMinZ, areaMinX + Box.POPULATION_AREA_SIZE - 1, 0, areaMinZ + Box.POPULATION_AREA_SIZE - 1);
        Map<String, Site> sites = new HashMap<>();
        for (StructureType type : large) {
            // An underground type is decided where its shell first meets a populating area, so
            // the shell's columns reach east and south past the extent and west and north of it.
            int shell = type.underground() ? type.spec().undergroundShell() : 0;
            int reach = (type.largestSide() + shell + Box.POPULATION_AREA_SIZE - 2) / Box.POPULATION_AREA_SIZE;
            int beyond = (shell + Box.POPULATION_AREA_SIZE - 1) / Box.POPULATION_AREA_SIZE;
            for (int ox = areaX - reach; ox <= areaX + beyond; ox++) {
                for (int oz = areaZ - reach; oz <= areaZ + beyond; oz++) {
                    if (ledger.decided().decided(type.id(), ox, oz)) {
                        continue;
                    }
                    Drawn d = Drawn.of(terrain.seed(), type, ox, oz);
                    // A candidate that does not reach this area is decided when one it reaches populates.
                    if (d == null || d.decidingColumns.withinColumns(area) == null) {
                        continue;
                    }
                    try {
                        outcomes.add(decideOne(terrain, ledger, large, d, areaX, areaZ, sites));
                    } catch (RuntimeException e) {
                        // Costs this candidate only; the others of this area are still decided.
                        log.generationFailure(type.id(), e);
                    }
                }
            }
        }
        return outcomes;
    }

    /**
     * The highest-ranking candidate of the large types that ranks above this one, may stand there
     * by its type's dimension and biome rules, passes its own site checks (ground, height,
     * foundation, entrances, vanilla pieces), and cannot be reserved with this one at the heights
     * both were found ({@link PlacementLedger#between}); null when there is none. Its old-terrain
     * check, its own rivals and the reservations are not looked at, so this looks one level deep
     * only. Site answers are kept for the call in {@code sites}, by {@link #siteKey}.
     */
    @Nullable
    private Rival outranking(PlanTerrain terrain, List<StructureType> large, Drawn d, Candidate found, Map<String, Site> sites) {
        Drawn best = null;
        RejectionReason bestReason = null;
        for (StructureType other : large) {
            SpacingRule mine = spacingRule(d.type.spec());
            SpacingRule theirs = spacingRule(other.spec());
            // The chunks whose candidates could come that close: within the larger clearance of
            // the columns this one needs, or over the other type's shell.
            int otherShell = other.underground() ? other.spec().undergroundShell() : 0;
            int reach = Math.max(d.type.spec().spacing(), other.spec().spacing()) + 1 + otherShell;
            Box near = d.decidingColumns;
            int lowest = Box.populationAreaChunk(near.minX() - reach - other.largestSide() + 1);
            int highest = Box.populationAreaChunk(near.maxX() + reach);
            int lowestZ = Box.populationAreaChunk(near.minZ() - reach - other.largestSide() + 1);
            int highestZ = Box.populationAreaChunk(near.maxZ() + reach);
            for (int ox = lowest; ox <= highest; ox++) {
                for (int oz = lowestZ; oz <= highestZ; oz++) {
                    if (other == d.type && ox == d.originX && oz == d.originZ) {
                        continue;
                    }
                    Drawn rival = Drawn.of(terrain.seed(), other, ox, oz);
                    if (rival == null || !rival.outranks(d) || (best != null && !rival.outranks(best))
                            || !mayConflict(d, rival, mine, theirs)
                            || !SiteRules.dimensionAllowed(other.spec(), terrain.dimension(), terrain.hasSkyLight())
                            || !biomesAllowed(terrain, other.spec(), rival.columns, rival.choice.anchorX, rival.choice.anchorZ)) {
                        continue;
                    }
                    Site site = sites.computeIfAbsent(siteKey(other, ox, oz), k -> site(terrain, rival.type, rival.choice, false));
                    RejectionReason pair = site.reason == null ? PlacementLedger.between(found, site.candidate) : null;
                    if (pair != null) {
                        best = rival;
                        bestReason = pair;
                    }
                }
            }
        }
        return best == null ? null : new Rival(best, bestReason);
    }

    /** The key of a candidate's site answer in the map of one planning call. */
    private static String siteKey(StructureType type, int originX, int originZ) {
        return type.id() + " " + originX + " " + originZ;
    }

    /** The candidate that outranks another, and the rule the two would break at their heights. */
    private static final class Rival {
        final Drawn drawn;
        final RejectionReason reason;

        Rival(Drawn drawn, RejectionReason reason) {
            this.drawn = drawn;
            this.reason = reason;
        }
    }

    /**
     * True when the two candidates may break a reservation rule at some heights: too close by the
     * spacing rule, which does not depend on height, or over common columns, their own or their
     * shells'. Read before the rival's ground, which is read only then.
     */
    private static boolean mayConflict(Drawn d, Drawn rival, SpacingRule mine, SpacingRule theirs) {
        return mine.tooClose(d.space, theirs, rival.space) || rival.decidingColumns.sharesColumnsWith(d.decidingColumns);
    }

    /** What the site checks of a candidate found: a reason with its detail, or the height, foundation and candidate. */
    private static final class Site {
        @Nullable
        final RejectionReason reason;
        @Nullable
        final String detail;
        final Foundation foundation;
        @Nullable
        final Candidate candidate;

        Site(@Nullable RejectionReason reason, @Nullable String detail, Foundation foundation, @Nullable Candidate candidate) {
            this.reason = reason;
            this.detail = detail;
            this.foundation = foundation;
            this.candidate = candidate;
        }

        static Site refused(RejectionReason reason, @Nullable String detail) {
            return new Site(reason, detail, Foundation.NONE, null);
        }
    }

    /**
     * The site checks of a large candidate, which read ground: ground (corner chunks first,
     * stopping at the first liquid or too uneven column), height, foundation and the template's
     * own entrances, then every vanilla piece at the height found. Measured into the foundation
     * statistics when {@code measured}.
     */
    private Site site(PlanTerrain terrain, StructureType type, Choice choice, boolean measured) {
        if (type.underground()) {
            return undergroundSite(terrain, type, choice.template, choice.rotation, choice.anchorX, choice.anchorZ, choice.heightStart,
                    Purpose.GENERATION);
        }
        StructureTypeSpec spec = type.spec();
        Template template = choice.template;
        Rotation rotation = choice.rotation;
        int anchorX = choice.anchorX;
        int anchorZ = choice.anchorZ;
        TemplateView view = template.view(rotation);
        Box columns = view.extent().offset(anchorX, 0, anchorZ);
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int[] chunk : cornersFirst(columns)) {
            String unreadable = terrain.readable(chunk[0], chunk[1]);
            if (unreadable != null) {
                return Site.refused(unreadable.equals(RejectionReason.OLD_TERRAIN.displayName()) ? RejectionReason.OLD_TERRAIN : RejectionReason.TERRAIN,
                        "chunk " + chunk[0] + " " + chunk[1] + ": " + unreadable);
            }
            for (int x = Math.max(columns.minX(), chunk[0] << 4); x <= Math.min(columns.maxX(), (chunk[0] << 4) + 15); x++) {
                for (int z = Math.max(columns.minZ(), chunk[1] << 4); z <= Math.min(columns.maxZ(), (chunk[1] << 4) + 15); z++) {
                    int g = terrain.groundHeight(x, z, spec.allowWater());
                    if (g == Terrain.LIQUID) {
                        return Site.refused(RejectionReason.LIQUID, null);
                    }
                    lowest = Math.min(lowest, g);
                    highest = Math.max(highest, g);
                    if (!SiteRules.evenEnough(lowest, highest, type.maxGroundVariation())) {
                        return Site.refused(RejectionReason.TERRAIN, null);
                    }
                }
            }
        }
        int anchorY = anchorY(spec.hillsideExcavation(), lowest, highest, template.declarations().groundLevel());
        if (anchorY < 1 || anchorY + template.sizeY() > terrain.buildHeight()) {
            return Site.refused(RejectionReason.TERRAIN, null);
        }
        Foundation foundation = foundation(terrain, view, anchorX, anchorY, anchorZ, type.foundationDepth());
        if (measured) {
            stats.foundationNeeded(foundation == null ? -1 : foundation.deepest());
        }
        if (foundation == null || !ownEntrancesOpen(terrain, template, view, rotation, anchorX, anchorY, anchorZ)) {
            return Site.refused(RejectionReason.TERRAIN, null);
        }
        Candidate candidate = candidate(type, template, view, rotation, terrain.dimension(), anchorX, anchorY, anchorZ, foundation,
                Purpose.GENERATION);
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(candidate, terrain.vanillaPieces(PlacementLedger.vanillaArea(candidate)),
                p -> p.counted);
        if (near != null) {
            return Site.refused(RejectionReason.VANILLA, near.toString());
        }
        return new Site(null, null, foundation, candidate);
    }

    /**
     * The site checks of an underground candidate: the chunks under its
     * structure space and shell made readable (corner chunks first), every height of its type's
     * range tried from the seeded start until its structure space, shell and cover hold
     * ({@link UndergroundFit}), then the vanilla pieces as they count underground, kept the margin
     * away from what it occupies, changes or protects and from its shell and cover too, so a
     * corridor or room of a vanilla structure never opens into the rock around it. It is never
     * moved sideways and has no foundation.
     */
    private static Site undergroundSite(Terrain terrain, StructureType type, Template template, Rotation rotation, int anchorX, int anchorZ,
                                        int start, Purpose purpose) {
        StructureTypeSpec spec = type.spec();
        TemplateView view = template.view(rotation);
        List<Box> space = view.structureSpace().offset(anchorX, 0, anchorZ).boxes();
        int shell = spec.undergroundShell();
        int cover = spec.undergroundCover();
        Box columns = UndergroundFit.shellColumns(space, shell);
        for (int[] chunk : cornersFirst(columns)) {
            String unreadable = terrain.readable(chunk[0], chunk[1]);
            if (unreadable != null) {
                return Site.refused(unreadable.equals(RejectionReason.OLD_TERRAIN.displayName()) ? RejectionReason.OLD_TERRAIN : RejectionReason.TERRAIN,
                        "chunk " + chunk[0] + " " + chunk[1] + ": " + unreadable);
            }
        }
        int[] range = UndergroundFit.anchorRange(spec.undergroundMinY(), spec.undergroundMaxY(), template.sizeY());
        UndergroundFit.Result fit = UndergroundFit.find(terrain::undergroundKind, space, range[0], range[1], start, shell, cover);
        if (!fit.fits()) {
            return Site.refused(fit.reason, fit.detail);
        }
        Candidate candidate = candidate(type, template, view, rotation, terrain.dimension(), anchorX, fit.anchorY, anchorZ, Foundation.NONE,
                purpose);
        VolumeSet guarded = keptFromVanilla(candidate, space, fit.anchorY, shell, cover);
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(guarded, terrain.vanillaPieces(PlacementLedger.vanillaArea(guarded)),
                p -> p.below);
        if (near != null) {
            return Site.refused(RejectionReason.VANILLA, near.belowText());
        }
        return new Site(null, null, Foundation.NONE, candidate);
    }

    /**
     * What an underground candidate keeps the vanilla margin away from: what it occupies, changes
     * or protects, and the shell and cover around its structure space (given at anchor height 0)
     * at the anchor height.
     */
    private static VolumeSet keptFromVanilla(Candidate candidate, List<Box> spaceAtZero, int anchorY, int shell, int cover) {
        return PlacementLedger.vanillaSpace(candidate).union(VolumeSet.of(UndergroundFit.guarded(spaceAtZero, anchorY, shell, cover)));
    }

    /** The number of anchor heights an underground type's range gives a template; 0 for a surface type. */
    private static int heights(StructureType type, Template template) {
        if (!type.underground()) {
            return 0;
        }
        int[] range = UndergroundFit.anchorRange(type.spec().undergroundMinY(), type.spec().undergroundMaxY(), template.sizeY());
        return Math.max(0, range[1] - range[0] + 1);
    }

    /** Decides one candidate, records it decided and counts and logs its outcome. */
    private Outcome decideOne(PlanTerrain terrain, PlacementLedger ledger, List<StructureType> large, Drawn d, int areaX, int areaZ,
                              Map<String, Site> sites) {
        StructureType type = d.type;
        Choice choice = d.choice;
        stats.candidate();
        long start = System.nanoTime();
        Outcome outcome;
        try {
            outcome = decide(terrain, ledger, large, d, areaX, areaZ, sites);
        } catch (RuntimeException e) {
            ledger.markDecided(type.id(), d.originX, d.originZ);
            stats.rejected(RejectionReason.INVALID);
            log.candidateRejected(d.originX, d.originZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                    RejectionReason.INVALID);
            stats.checkTime(System.nanoTime() - start);
            throw e;
        }
        ledger.markDecided(type.id(), d.originX, d.originZ);
        if (outcome.reason != null) {
            stats.rejected(outcome.reason);
            log.candidateRejected(d.originX, d.originZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                    outcome.reason, outcome.detail);
        } else {
            stats.approved(terrain.dimension(), outcome.placement.id());
            log.candidateApproved(d.originX, d.originZ, type.id(), choice.template.id(), choice.rotation.label(), choice.anchorX, choice.anchorZ,
                    outcome.placement.id());
        }
        stats.checkTime(System.nanoTime() - start);
        return outcome;
    }

    /**
     * Every check of a large candidate after the chance roll, in their fixed order, cheap ones
     * first: dimension, biome, the reservation rules that hold at any height (external, spacing, limit),
     * vanilla pieces that count at every height, new terrain (a chunk in the save that is not
     * loaded has unknown age and counts as old, as does a population area it would write into
     * that has populated already), the site checks (see {@link #site}), a higher-ranking
     * candidate that passes its own site checks and cannot be reserved with this one (spacing),
     * then the ledger's reservation of the whole placement with its slot.
     */
    private Outcome decide(PlanTerrain terrain, PlacementLedger ledger, List<StructureType> large, Drawn d, int areaX, int areaZ,
                           Map<String, Site> sites) {
        StructureType type = d.type;
        Choice choice = d.choice;
        Template template = choice.template;
        Rotation rotation = choice.rotation;
        int anchorX = choice.anchorX;
        int anchorZ = choice.anchorZ;
        TemplateView view = template.view(rotation);
        Box columns = view.extent().offset(anchorX, 0, anchorZ);
        Outcome early = rulesBeforeGround(terrain, ledger, type, template, view, rotation, anchorX, anchorZ, Purpose.GENERATION);
        if (early != null) {
            return early;
        }
        Box written = view.structureSpace().union(view.terrainChangeSpace()).bounds().offset(anchorX, 0, anchorZ).union(d.decidingColumns);
        String old = oldTerrain(terrain, d.decidingColumns, written, areaX, areaZ);
        if (old != null) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN, old);
        }
        Site site = site(terrain, type, choice, true);
        sites.put(siteKey(type, d.originX, d.originZ), site);
        if (site.reason != null) {
            return Outcome.rejected(site.reason, site.detail);
        }
        Rival rival = outranking(terrain, large, d, site.candidate, sites);
        if (rival != null) {
            Drawn r = rival.drawn;
            return Outcome.rejected(RejectionReason.SPACING, "the candidate of " + r.type.id() + " made by chunk " + r.originX + " "
                    + r.originZ + " ranks higher, could stand there and the two cannot both be reserved (" + rival.reason.displayName() + ")");
        }
        return Outcome.of(ledger.reserve(site.candidate), template, site.foundation);
    }

    /**
     * The checks of a large candidate made before its ground is read, in their fixed order, for
     * generation and for a test placement alike: dimension, biome, the ledger's rules that do
     * not depend on height ("external", "spacing", "limit"), then the vanilla pieces that count
     * at every height (for an underground candidate: that it meets at every height of its range).
     * Null when it passes them.
     */
    @Nullable
    private static Outcome rulesBeforeGround(Terrain terrain, PlacementLedger ledger, StructureType type, Template template, TemplateView view,
                                             Rotation rotation, int anchorX, int anchorZ, Purpose purpose) {
        StructureTypeSpec spec = type.spec();
        if (!SiteRules.dimensionAllowed(spec, terrain.dimension(), terrain.hasSkyLight())) {
            return Outcome.rejected(RejectionReason.DIMENSION);
        }
        if (!biomesAllowed(terrain, spec, view.extent().offset(anchorX, 0, anchorZ), anchorX, anchorZ)) {
            return Outcome.rejected(RejectionReason.BIOME);
        }
        // At height 0 for now: only rules that hold at any height are applied to it.
        Candidate anyHeight = candidate(type, template, view, rotation, terrain.dimension(), anchorX, 0, anchorZ, Foundation.NONE, purpose);
        RejectionReason geometry = ledger.refusalAtAnyHeight(anyHeight);
        if (geometry != null) {
            return Outcome.rejected(geometry);
        }
        int top = terrain.buildHeight() - 1;
        if (type.underground()) {
            return undergroundBeforeGround(terrain, type, template, view, rotation, anchorX, anchorZ, purpose, top);
        }
        List<VanillaStructureIndex.Piece> everyHeight = new ArrayList<>();
        for (VanillaStructureIndex.Piece p : terrain.vanillaPieces(PlacementLedger.vanillaArea(anyHeight))) {
            if (p.counted.minY() <= 0 && p.counted.maxY() >= top) {
                everyHeight.add(p);
            }
        }
        VanillaStructureIndex.Piece tall = PlacementLedger.nearVanilla(anyHeight, everyHeight, p -> p.counted);
        if (tall != null) {
            return Outcome.rejected(RejectionReason.VANILLA, tall.toString());
        }
        return null;
    }

    /**
     * For an underground candidate, the vanilla pieces it meets at every height of its range, so
     * they refuse it before its ground is read: a piece that reaches the top of the world (a
     * village or temple piece down to its gap, or a piece that counts at every height)
     * and meets what the candidate occupies, changes or protects, or its shell and cover, at the
     * lowest anchor height meets them at every higher one too. Other pieces are checked once a
     * height fits.
     */
    @Nullable
    private static Outcome undergroundBeforeGround(Terrain terrain, StructureType type, Template template, TemplateView view, Rotation rotation,
                                                   int anchorX, int anchorZ, Purpose purpose, int top) {
        StructureTypeSpec spec = type.spec();
        int lowest = UndergroundFit.anchorRange(spec.undergroundMinY(), spec.undergroundMaxY(), template.sizeY())[0];
        Candidate atLowest = candidate(type, template, view, rotation, terrain.dimension(), anchorX, lowest, anchorZ, Foundation.NONE, purpose);
        VolumeSet guarded = keptFromVanilla(atLowest, view.structureSpace().offset(anchorX, 0, anchorZ).boxes(), lowest,
                spec.undergroundShell(), spec.undergroundCover());
        List<VanillaStructureIndex.Piece> toTop = new ArrayList<>();
        for (VanillaStructureIndex.Piece p : terrain.vanillaPieces(PlacementLedger.vanillaArea(guarded))) {
            if (p.below.maxY() >= top) {
                toTop.add(p);
            }
        }
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(guarded, toTop, p -> p.below);
        return near == null ? null : Outcome.rejected(RejectionReason.VANILLA, near.belowText());
    }

    /**
     * Why the candidate would touch old terrain, or null: a chunk under its columns that was
     * generated before the library was active or exists in the save without being loaded (its age
     * cannot be read without loading it), or a population area it would write into, other than the
     * populating one, that has populated already or whose chunk has unknown age, so its part could
     * never be written. For an underground candidate {@code columns} and {@code written} hold its
     * shell's columns too, since a part checks the shell's rock in each area it meets.
     */
    @Nullable
    private static String oldTerrain(PlanTerrain terrain, Box columns, Box written, int areaX, int areaZ) {
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                if (terrain.age(cx, cz) == PlanTerrain.Age.OLD) {
                    return "chunk " + cx + " " + cz + " is old or of unknown age";
                }
            }
        }
        for (int ax = Box.populationAreaChunk(written.minX()); ax <= Box.populationAreaChunk(written.maxX()); ax++) {
            for (int az = Box.populationAreaChunk(written.minZ()); az <= Box.populationAreaChunk(written.maxZ()); az++) {
                if (ax == areaX && az == areaZ) {
                    continue;
                }
                if (terrain.populated(ax, az) || terrain.age(ax, az) == PlanTerrain.Age.OLD) {
                    return "the population area of chunk " + ax + " " + az + " has populated already or its chunk is of unknown age";
                }
            }
        }
        return null;
    }

    /** The chunks under the columns, the four corner chunks first, so an uneven or wet corner stops the check early. */
    static List<int[]> cornersFirst(Box columns) {
        int x0 = columns.minX() >> 4;
        int x1 = columns.maxX() >> 4;
        int z0 = columns.minZ() >> 4;
        int z1 = columns.maxZ() >> 4;
        List<int[]> order = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int[][] corners = {{x0, z0}, {x1, z1}, {x1, z0}, {x0, z1}};
        for (int[] c : corners) {
            if (seen.add(posKey(c[0], 0, c[1]))) {
                order.add(c);
            }
        }
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                if (seen.add(posKey(cx, 0, cz))) {
                    order.add(new int[] {cx, cz});
                }
            }
        }
        return order;
    }

    /** The candidate a template at an anchor makes, with its type's rules; built in parts when its type is. */
    private static Candidate candidate(StructureType type, Template template, TemplateView view, Rotation rotation, int dimension, int anchorX,
                                       int anchorY, int anchorZ, Foundation foundation, Purpose purpose) {
        StructureTypeSpec spec = type.spec();
        Candidate candidate = new Candidate(type.id(), template.id(), dimension, anchorX, anchorY, anchorZ, rotation,
                view.structureSpace().offset(anchorX, anchorY, anchorZ),
                view.terrainChangeSpace().offset(anchorX, anchorY, anchorZ).union(foundation.volume()),
                view.accessRoutesAt(anchorX, anchorY, anchorZ), view.accessSupport().offset(anchorX, anchorY, anchorZ),
                spacingRule(spec), purpose == Purpose.TEST,
                OccurrenceLimit.of(spec.occurrenceLimit(), spec.limitScope() == StructureTypeSpec.LimitScope.SAVE))
                .withBuildRecord(foundation.volume(), template.identity());
        if (purpose.requestKey != null) {
            Box whole = view.whole();
            candidate = candidate.requested(purpose.requestKey, view.markersAt(anchorX, anchorY, anchorZ),
                    new BlockPos(anchorX + whole.maxX(), anchorY + whole.maxY(), anchorZ + whole.maxZ()));
        }
        if (type.underground()) {
            // Built in parts; the ground settings of the surface do not apply underground.
            return candidate.underground(spec.undergroundShell(), spec.undergroundCover());
        }
        return type.builtInParts() ? candidate.inParts().withPlanSettings(type.maxGroundVariation(), type.foundationDepth(), spec.hillsideExcavation(),
                spec.allowWater()) : candidate;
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
            outcome = checkAndReserve(terrain, ledger, type, choice.template, choice.rotation, choice.anchorX, choice.anchorZ,
                    Purpose.GENERATION);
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
        /** For an underground type, where in its range of heights the search starts; 0 otherwise. */
        final int heightStart;

        private Choice(Template template, Rotation rotation, int anchorX, int anchorZ, int heightStart) {
            this.template = template;
            this.rotation = rotation;
            this.anchorX = anchorX;
            this.anchorZ = anchorZ;
            this.heightStart = heightStart;
        }

        static Choice draw(StructureType type, int chunkX, int chunkZ, Random random) {
            Template template = chooseTemplate(type, random);
            Rotation rotation = chooseRotation(type, random);
            Box extentAtOrigin = template.view(rotation).extent();
            int[] xs = SiteRules.anchorRange(chunkX, extentAtOrigin.minX(), extentAtOrigin.maxX());
            int[] zs = SiteRules.anchorRange(chunkZ, extentAtOrigin.minZ(), extentAtOrigin.maxZ());
            int anchorX = xs[1] >= xs[0] ? xs[0] + random.nextInt(xs[1] - xs[0] + 1) : 0;
            int anchorZ = zs[1] >= zs[0] ? zs[0] + random.nextInt(zs[1] - zs[0] + 1) : 0;
            return new Choice(template, rotation, anchorX, anchorZ, 0);
        }

        /**
         * The choices of a large candidate of a chunk: template and rotation as {@link #draw}
         * draws them, then anchor columns that put the rotated extent's lowest corner in the
         * chunk's population area, from where the extent reaches east and south; for an
         * underground type then the height its search starts at.
         */
        static Choice drawPlanned(StructureType type, int chunkX, int chunkZ, Random random) {
            Template template = chooseTemplate(type, random);
            Rotation rotation = chooseRotation(type, random);
            Box extentAtOrigin = template.view(rotation).extent();
            int anchorX = Box.populationAreaMin(chunkX) - extentAtOrigin.minX() + random.nextInt(Box.POPULATION_AREA_SIZE);
            int anchorZ = Box.populationAreaMin(chunkZ) - extentAtOrigin.minZ() + random.nextInt(Box.POPULATION_AREA_SIZE);
            int heights = heights(type, template);
            return new Choice(template, rotation, anchorX, anchorZ, heights > 0 ? random.nextInt(heights) : 0);
        }
    }

    /**
     * Test-places a structure type with its anchor columns at the given spot. Every rule of
     * generation applies except the chance roll; the height comes from the ground as in
     * generation. A placement is recorded as a test and built at once. The statistics do not count
     * a test placement. This method never loads chunks.
     *
     * @param rotation the rotation to use, or null to draw one as generation draws it
     */
    public TestPlacement testPlace(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ,
                                   @Nullable Rotation rotation) {
        Outcome outcome = evaluateTest(new WorldTerrain(world, newTerrain, vanilla), ledger, type, anchorX, anchorZ, rotation);
        if (outcome.notAttempted != null) {
            return TestPlacement.notAttempted(outcome.notAttempted + (outcome.needed == null ? "" : "; run the command near the spot"));
        }
        if (outcome.reason != null) {
            return TestPlacement.refused(outcome.reason, outcome.detail);
        }
        PlacementBuilder.Step stop = buildNow(world, ledger, type, outcome);
        return TestPlacement.placed(outcome.placement, stop == PlacementBuilder.Step.FINISHED ? null : stop.label);
    }

    /**
     * Builds a test or requested placement just reserved, whole and at once: every chunk under and
     * beside it is loaded and decorated.
     *
     * @return the step the build stopped at, {@link PlacementBuilder.Step#FINISHED} unless pause points are on
     */
    PlacementBuilder.Step buildNow(World world, PlacementLedger ledger, StructureType type, Outcome outcome) {
        if (outcome.placement.builtInParts()) {
            parts.buildWhole(world, ledger, outcome.placement, type, outcome.template, outcome.foundation);
            return PlacementBuilder.Step.FINISHED;
        }
        return builder.build(world, ledger, outcome.placement, type, outcome.template, outcome.foundation,
                PlacementBuilder.footprintColumns(outcome.placement, outcome.template));
    }

    /**
     * Why a placement outside world generation cannot be made whatever the spot: the type is
     * disabled or does not allow the rotation. Null when it can.
     *
     * @param rotation the rotation asked for, or null for one the library draws
     */
    @Nullable
    static String notPlaceable(StructureType type, @Nullable Rotation rotation) {
        if (!type.enabled()) {
            return "structure type " + type.id() + " is disabled: " + String.join("; ", type.disabledReasons());
        }
        if (rotation != null && !type.rotations().contains(rotation)) {
            return "rotation " + rotation.label() + " is not allowed for " + type.id() + "; allowed: " + allowedRotations(type);
        }
        return null;
    }

    /** A test placement up to its reservation. */
    Outcome evaluateTest(Terrain terrain, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation) {
        String notPlaceable = notPlaceable(type, rotation);
        return notPlaceable != null ? Outcome.notAttempted(notPlaceable) : evaluateAt(terrain, ledger, type, anchorX, anchorZ, rotation, Purpose.TEST);
    }

    /**
     * Decides a mod's request under a key not used before in the dimension, up to its reservation,
     * for an enabled type and a rotation it allows. Land that players have seen and a spot with a
     * block that saves data are refused too. Loads no chunk. The statistics count it like a
     * candidate of world generation, once its chunks are there.
     */
    Outcome decideRequest(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, Rotation rotation, String key) {
        return evaluateRequest(new WorldTerrain(world, newTerrain, vanilla), RequestedLand.of(world, visited), ledger, type, anchorX, anchorZ, rotation, key);
    }

    Outcome evaluateRequest(Terrain terrain, RequestedLand land, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ,
                            Rotation rotation, String key) {
        long start = System.nanoTime();
        Outcome outcome = evaluateAt(terrain, ledger, type, anchorX, anchorZ, rotation, Purpose.request(key, land));
        if (outcome.candidate()) {
            stats.candidate();
            if (outcome.reason != null) {
                stats.rejected(outcome.reason);
            } else {
                stats.approved(terrain.dimension(), outcome.placement.id());
            }
            stats.checkTime(System.nanoTime() - start);
        }
        return outcome;
    }

    /**
     * Decides a placement with its anchor columns at a given spot, up to its reservation, by every
     * rule of generation but the chance roll. Nothing is attempted while the game decorates land,
     * or when a chunk of {@link NeededChunks} is not loaded or not yet decorated by the game.
     *
     * @param rotation an allowed rotation, or null to draw one as generation draws it
     */
    private Outcome evaluateAt(Terrain terrain, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation,
                               Purpose purpose) {
        // Drawn the way generation draws them, from a source seeded by the world seed, the
        // anchor's chunk and the type, so the same spot gives the same result. This is not
        // the choice generation would make for that spot.
        Random random = new Random(seed(terrain.seed(), anchorX >> 4, anchorZ >> 4, type.id()));
        Template template = chooseTemplate(type, random);
        Rotation chosen = chooseRotation(type, random);
        if (rotation != null) {
            chosen = rotation;
        }
        int heights = heights(type, template);
        int heightStart = heights > 0 ? random.nextInt(heights) : 0;
        RequiredChunks needed = NeededChunks.of(type, anchorX, anchorZ, chosen);
        if (terrain.decorationRunning()) {
            return Outcome.notReady(needed, "the game is generating land right now; ask again in a later tick");
        }
        for (int cx = needed.minChunkX(); cx <= needed.maxChunkX(); cx++) {
            for (int cz = needed.minChunkZ(); cz <= needed.maxChunkZ(); cz++) {
                if (!terrain.isLoadedAndDecorated(cx, cz)) {
                    return Outcome.notReady(needed, "chunk " + cx + ", " + cz + " under or next to the structure is not loaded or not yet decorated");
                }
            }
        }
        if (type.builtInParts()) {
            // A large or underground type is checked in the order generation decides it.
            Outcome early = rulesBeforeGround(terrain, ledger, type, template, template.view(chosen), chosen, anchorX, anchorZ, purpose);
            if (early != null) {
                return early;
            }
        }
        if (type.underground()) {
            if (!allNewTerrain(terrain, NeededChunks.columns(type, template.view(chosen), anchorX, anchorZ))) {
                return Outcome.rejected(RejectionReason.OLD_TERRAIN);
            }
            Outcome seen = seenByPlayers(template.view(chosen).extent().offset(anchorX, 0, anchorZ), purpose);
            if (seen != null) {
                return seen;
            }
            Site site = undergroundSite(terrain, type, template, chosen, anchorX, anchorZ, heightStart, purpose);
            if (site.reason != null) {
                return Outcome.rejected(site.reason, site.detail);
            }
            Outcome occupied = occupied(site.candidate, purpose);
            return occupied != null ? occupied : Outcome.of(ledger.reserve(site.candidate), template, Foundation.NONE);
        }
        return checkAndReserve(terrain, ledger, type, template, chosen, anchorX, anchorZ, purpose);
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
                                    int anchorX, int anchorZ, Purpose purpose) {
        StructureTypeSpec spec = type.spec();
        if (!SiteRules.dimensionAllowed(spec, terrain.dimension(), terrain.hasSkyLight())) {
            return Outcome.rejected(RejectionReason.DIMENSION);
        }
        TemplateView view = template.view(rotation);
        Box columns = view.extent().offset(anchorX, 0, anchorZ);
        if (!biomesAllowed(terrain, spec, columns, anchorX, anchorZ)) {
            return Outcome.rejected(RejectionReason.BIOME);
        }
        if (!allNewTerrain(terrain, columns)) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN);
        }
        Outcome seen = seenByPlayers(columns, purpose);
        if (seen != null) {
            return seen;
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
        int anchorY = anchorY(spec.hillsideExcavation(), lowest, highest, template.declarations().groundLevel());
        if (anchorY < 1 || anchorY + template.sizeY() > terrain.buildHeight()) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }
        Foundation foundation = foundation(terrain, view, anchorX, anchorY, anchorZ, type.foundationDepth());
        if (foundation == null || !ownEntrancesOpen(terrain, template, view, rotation, anchorX, anchorY, anchorZ)) {
            return Outcome.rejected(RejectionReason.TERRAIN);
        }

        Candidate candidate = candidate(type, template, view, rotation, terrain.dimension(), anchorX, anchorY, anchorZ, foundation,
                purpose);
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(candidate, terrain.vanillaPieces(PlacementLedger.vanillaArea(candidate)),
                p -> p.counted);
        if (near != null) {
            return Outcome.rejected(RejectionReason.VANILLA, near.toString());
        }
        Outcome occupied = occupied(candidate, purpose);
        return occupied != null ? occupied : Outcome.of(ledger.reserve(candidate), template, foundation);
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

    /**
     * The anchor height from the ground of a placement's columns: with hillside excavation off
     * the template's ground layer sits on the highest ground, with it on on the lowest.
     */
    static int anchorY(boolean hillsideExcavation, int lowest, int highest, int groundLevel) {
        return (hillsideExcavation ? lowest : highest) - groundLevel;
    }

    /**
     * The ground a column under a placed floor may have, as {lowest, highest}: the floor's ground
     * and up to the variation below it, or above it with hillside excavation on, as
     * {@link #anchorY} put the floor on the highest or the lowest ground.
     */
    static int[] groundBand(boolean hillsideExcavation, int floorGround, int variation) {
        return hillsideExcavation ? new int[] {floorGround, floorGround + variation} : new int[] {floorGround - variation, floorGround};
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
        return foundation(terrain, view, anchorX, anchorY, anchorZ, depth, (x, z) -> true);
    }

    /** Which world columns a foundation is worked out for. */
    interface Columns {
        boolean includes(int x, int z);
    }

    /** {@link #foundation(Terrain, TemplateView, int, int, int, int)} for the floor columns the filter includes only. */
    @Nullable
    static Foundation foundation(Terrain terrain, TemplateView view, int anchorX, int anchorY, int anchorZ, int depth, Columns columns) {
        VolumeSet clear = view.clear().offset(anchorX, anchorY, anchorZ);
        VolumeSet keep = view.preserve().offset(anchorX, anchorY, anchorZ).union(clear);
        List<Foundation.Fill> fills = new ArrayList<>();
        int deepest = 0;
        for (FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            if (!columns.includes(x, z)) {
                continue;
            }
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
            deepest = Math.max(deepest, top - g);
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
        return fills.isEmpty() && deepest == 0 ? Foundation.NONE : new Foundation(fills, deepest);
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

    /**
     * For a request, the refusal when a player has seen a chunk under the template's columns, which
     * are all the chunks the build could write into; otherwise null.
     */
    @Nullable
    private static Outcome seenByPlayers(Box columns, Purpose purpose) {
        if (purpose.land != null) {
            for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
                for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                    if (purpose.land.visited(cx, cz)) {
                        return Outcome.rejected(RejectionReason.VISITED, "a player has seen chunk " + cx + " " + cz);
                    }
                }
            }
        }
        return null;
    }

    /**
     * For a request, the refusal when a block with saved data of its own stands where the build
     * would change blocks: the one sign of a structure that no rule knows. Otherwise null.
     */
    @Nullable
    private static Outcome occupied(Candidate candidate, Purpose purpose) {
        String found = purpose.land == null ? null : purpose.land.blockWithData(candidate.occupied());
        return found == null ? null : Outcome.rejected(RejectionReason.OCCUPIED, found);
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
