package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.DimensionRule;
import com.mahghuuuls.structureabstractions.definition.LoadedRooms;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.ReserveResult;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

/**
 * Decides whether a structure type gets a placement, and builds it when it does: in a
 * populating chunk during world generation, at an operator's chosen spot for a test
 * placement, or at the spot another mod requests ({@link RequestService}). All use one rule path. A large or underground type (see {@link #planIn}) is decided
 * once per candidate with its own fixed order and built in parts by the {@link PartBuilder}. The checks run in a fixed order and the first one that
 * fails is the candidate's only rejection reason: chance (generation only), the arrangement of random rooms, dimension, size,
 * biome, new terrain, liquid, ground variation and height, foundation depth and own entrances,
 * vanilla structure pieces (with the ledger's margin rule), then the ledger's
 * reservation rules.
 * Choices that do not depend on terrain (chance, template, rotation, anchor columns) come from a
 * random source seeded by the world seed, the chunk and the type, so they are the same whatever
 * order players explore in. During generation it reads only columns inside the populating
 * chunk's population area, apart from the anchor column of an anchor-scope biome check and the
 * columns beside a structure built in one step below a roof.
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
        /** True when no rule refused the candidate before its site was read. */
        private boolean readSite;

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

        private Outcome afterSite() {
            readSite = true;
            return this;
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
    private final VanillaStructureIndex vanilla;

    private final ServerRunRules rules;

    public CandidatePlanner(GenerationStats stats, DiagnosticLog log, PlacementBuilder builder, PartBuilder parts, NewTerrainTracker newTerrain,
                            VisitedLand visited, TerrainPreview preview, VanillaStructureIndex vanilla, ServerRunRules rules) {
        this.rules = rules;
        this.stats = stats;
        this.log = log;
        this.builder = builder;
        this.parts = parts;
        this.newTerrain = newTerrain;
        this.visited = visited;
        this.preview = preview;
        this.vanilla = vanilla;
    }

    /**
     * Plans the structure type in the populating chunk and, when a placement is reserved, builds
     * it at once. Building in the same step is what keeps every write inside the population area.
     */
    public void placeIn(World world, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        rules.check(world);
        Outcome outcome = evaluate(new WorldTerrain(world, newTerrain, vanilla, preview), ledger, chunkX, chunkZ, type);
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
        for (VanillaStructureIndex.Piece p : vanilla.near(world, area, p -> p.counted)) {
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

    /** The library's generator runs for the chunk: the game's own features of it are done. */
    void populationDone(World world, int chunkX, int chunkZ) {
        newTerrain.populationDone(world.provider.getDimension(), chunkX, chunkZ);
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
        rules.check(world);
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
        final SiteMode.Spot spot;
        /** Its structure space, at height 0: the spacing rule looks at columns only. */
        final VolumeSet space;
        /** The columns it is decided in: its extent, what its placement mode reads around it and its slope. */
        final Box decidingColumns;

        private Drawn(SiteMode mode, StructureType type, int originX, int originZ, double roll, Choice choice) {
            this.type = type;
            this.originX = originX;
            this.originZ = originZ;
            this.roll = roll;
            this.choice = choice;
            SiteMode.Spot drawn = new SiteMode.Spot(mode, type, choice.template, choice.rotation, choice.anchorX, choice.anchorZ, choice.heightStart, true);
            this.spot = choice.turns.isEmpty() ? drawn : drawn.open(choice.turns, true);
            // The turn of an open spot is not known yet, so it could take up any of its columns.
            this.space = spot.isOpen() ? VolumeSet.of(spot.columns) : spot.view.structureSpace().offset(choice.anchorX, 0, choice.anchorZ);
            // It is decided where these first meet a populating area, and they must all be new terrain.
            this.decidingColumns = spot.land;
        }

        /** True when this candidate ranks above the other: the lower roll, then the type id, then the chunk. */
        boolean outranks(Drawn other) {
            return outranks(roll, type, originX, originZ, other);
        }

        private static boolean outranks(double roll, StructureType type, int originX, int originZ, Drawn other) {
            if (roll != other.roll) {
                return roll < other.roll;
            }
            int byType = type.id().toString().compareTo(other.type.id().toString());
            if (byType != 0) {
                return byType < 0;
            }
            return originX != other.originX ? originX < other.originX : originZ < other.originZ;
        }

        /** The candidate of the type and chunk, or null when the chance roll gives none or its rooms have no arrangement. */
        @Nullable
        static Drawn of(Terrain terrain, StructureType type, int chunkX, int chunkZ) {
            return of(terrain, type, chunkX, chunkZ, null, null);
        }

        /**
         * {@link #of(Terrain, StructureType, int, int)} for a caller that needs only some of them, so that the others cost little.
         *
         * @param below  null for one that does not outrank this candidate
         * @param within null for random rooms that cannot have one of these columns; the other types are not asked
         */
        @Nullable
        static Drawn of(Terrain terrain, StructureType type, int chunkX, int chunkZ, @Nullable Drawn below, @Nullable Box within) {
            Random random = new Random(seed(terrain.seed(), chunkX, chunkZ, type.id()));
            double roll = random.nextDouble();
            if (roll >= type.spec().chance() || (below != null && !outranks(roll, type, chunkX, chunkZ, below))) {
                return null;
            }
            SiteMode mode = SiteMode.of(type, terrain);
            Choice choice = Choice.drawPlanned(mode, type, chunkX, chunkZ, random, within);
            return choice == null ? null : new Drawn(mode, type, chunkX, chunkZ, roll, choice);
        }

        /** Whether the chance roll of the type and chunk gives a candidate, but its rooms have no arrangement. */
        static boolean withoutLayout(Terrain terrain, StructureType type, int chunkX, int chunkZ) {
            Random random = new Random(seed(terrain.seed(), chunkX, chunkZ, type.id()));
            return type.rooms() != null && random.nextDouble() < type.spec().chance() && type.rooms().bounds(random.nextLong()) == null;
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
            if (rules.mayPlace(type) && type.builtInParts()) {
                large.add(type);
            }
        }
        int areaMinX = Box.populationAreaMin(areaX);
        int areaMinZ = Box.populationAreaMin(areaZ);
        Box area = Box.between(areaMinX, 0, areaMinZ, areaMinX + Box.POPULATION_AREA_SIZE - 1, 0, areaMinZ + Box.POPULATION_AREA_SIZE - 1);
        Map<String, Site> sites = new HashMap<>();
        for (StructureType type : large) {
            // A type is decided where the columns it needs first meet a populating area; those can
            // reach past its extent on every side.
            int around = around(terrain, type);
            int reach = (type.largestSide() + around + Box.POPULATION_AREA_SIZE - 2) / Box.POPULATION_AREA_SIZE;
            int beyond = (around + Box.POPULATION_AREA_SIZE - 1) / Box.POPULATION_AREA_SIZE;
            Box within = columnsAround(area, around);
            for (int ox = areaX - reach; ox <= areaX + beyond; ox++) {
                for (int oz = areaZ - reach; oz <= areaZ + beyond; oz++) {
                    if (ledger.decided().decided(type.id(), ox, oz)) {
                        continue;
                    }
                    Drawn d;
                    try {
                        d = Drawn.of(terrain, type, ox, oz, null, within);
                    } catch (RuntimeException e) {
                        // It has no place, and would fail again in every area around.
                        ledger.markDecided(type.id(), ox, oz);
                        stats.candidate();
                        stats.rejected(RejectionReason.INVALID);
                        log.candidateRejected(ox, oz, type.id(), null, null, 0, 0, RejectionReason.INVALID);
                        log.generationFailure(type.id(), e);
                        continue;
                    }
                    if (d == null && ox == areaX && oz == areaZ && Drawn.withoutLayout(terrain, type, ox, oz)) {
                        outcomes.add(refuseLayout(ledger, type, ox, oz));
                    }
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
     * by its type's dimension and biome rules and the world spawn, passes its own site checks (ground, height,
     * foundation, entrances, vanilla pieces), and cannot be reserved with this one at the heights
     * both were found ({@link PlacementLedger#between}); null when there is none. Its old-terrain
     * check, its own rivals and the reservations are not looked at, so this looks one level deep
     * only. Site answers are kept for the call in {@code sites}, by {@link #siteKey}.
     */
    @Nullable
    private Rival outranking(PlanTerrain terrain, PlacementLedger ledger, List<StructureType> large, Drawn d, Candidate found, Map<String, Site> sites) {
        Drawn best = null;
        RejectionReason bestReason = null;
        for (StructureType other : large) {
            SpacingRule mine = spacingRule(d.type.spec());
            SpacingRule theirs = spacingRule(other.spec());
            // The chunks whose candidates could come that close: within the larger clearance of
            // the columns this one needs, or over what the other type needs around it.
            int reach = Math.max(d.type.spec().spacing(), other.spec().spacing()) + 1
                    + around(terrain, other);
            Box near = d.decidingColumns;
            int lowest = Box.populationAreaChunk(near.minX() - reach - other.largestSide() + 1);
            int highest = Box.populationAreaChunk(near.maxX() + reach);
            int lowestZ = Box.populationAreaChunk(near.minZ() - reach - other.largestSide() + 1);
            int highestZ = Box.populationAreaChunk(near.maxZ() + reach);
            Box within = columnsAround(near, reach);
            for (int ox = lowest; ox <= highest; ox++) {
                for (int oz = lowestZ; oz <= highestZ; oz++) {
                    if (other == d.type && ox == d.originX && oz == d.originZ) {
                        continue;
                    }
                    // The best one so far outranks this candidate, so one that outranks it outranks both.
                    Drawn rival = rival(terrain, other, ox, oz, best == null ? d : best, within);
                    if (rival == null || !mayConflict(d, rival, mine, theirs)
                            || dimensionAndBiome(terrain, rival.spot, Purpose.GENERATION) != null || nearSpawn(terrain, rival.spot) != null) {
                        continue;
                    }
                    Site site = sites.computeIfAbsent(siteKey(other, ox, oz), k -> site(terrain, ledger, rival.spot, Purpose.GENERATION));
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

    /** The candidate of a chunk as a rival; one that cannot be made is none, and tells of it when it is decided itself. */
    @Nullable
    private static Drawn rival(Terrain terrain, StructureType type, int chunkX, int chunkZ, Drawn below, Box within) {
        try {
            return Drawn.of(terrain, type, chunkX, chunkZ, below, within);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** How far beside the extent of a candidate of the type the columns can lie that it needs. */
    private static int around(Terrain terrain, StructureType type) {
        int beforeWay = WaySearch.wanted(type.spec()) ? type.emptyEdge() : 0;
        return Math.max(SiteMode.of(type, terrain).reach(type.spec()) + beforeWay, type.slopeWidth());
    }

    private static Box columnsAround(Box columns, int blocks) {
        return Box.between(columns.minX() - blocks, columns.minY(), columns.minZ() - blocks, columns.maxX() + blocks, columns.maxY(), columns.maxZ() + blocks);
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
     * spacing rule, which does not depend on height, or over common columns, their own or those
     * their placement modes read around them. Read before the rival's ground, which is read only then.
     */
    private static boolean mayConflict(Drawn d, Drawn rival, SpacingRule mine, SpacingRule theirs) {
        return mine.tooClose(d.space, theirs, rival.space) || rival.decidingColumns.sharesColumnsWith(d.decidingColumns);
    }

    /** What the site checks of a candidate found: a reason with its detail, or the candidate; with what its mode's rules answered. */
    private static final class Site {
        final FoundSpot fit;
        @Nullable
        final RejectionReason reason;
        @Nullable
        final String detail;
        @Nullable
        final Candidate candidate;

        Site(FoundSpot fit, @Nullable RejectionReason reason, @Nullable String detail, @Nullable Candidate candidate) {
            this.fit = fit;
            this.reason = reason;
            this.detail = detail;
            this.candidate = candidate;
        }

        static Site refused(FoundSpot fit) {
            return refused(fit, fit.reason, fit.detail);
        }

        static Site refused(FoundSpot fit, RejectionReason reason, @Nullable String detail) {
            return new Site(fit, reason, detail, null);
        }
    }

    /**
     * The site checks of a candidate at a spot, the ones that read ground: the rules of its
     * placement mode, which give the height, then its slope, then every vanilla piece at that height. A mode that picks
     * a course through the land is told what the ledger and the vanilla pieces hold there.
     */
    private static Site site(Terrain terrain, PlacementLedger ledger, SiteMode.Spot spot, Purpose purpose) {
        SiteMode mode = spot.mode;
        FoundSpot fit = mode.fit(terrain, spot, area -> {
            List<Box> taken = ledger.takenNear(area, spot.type.id(), spot.anchorX, spot.anchorZ);
            for (VanillaStructureIndex.Piece piece : terrain.vanillaPieces(PlacementLedger.vanillaArea(VolumeSet.of(area)), mode::counted)) {
                taken.add(PlacementLedger.withMargin(mode.counted(piece)));
            }
            return taken;
        });
        if (fit.reason == null) {
            fit = SoftSlope.beside(terrain, spot, fit);
        }
        if (fit.reason != null) {
            return Site.refused(fit);
        }
        if (TheEnd.is(terrain)) {
            // Asked only now: it makes land around a spot that fits, which costs more than the check itself.
            String unknown = terrain.knowStarts(spot.land);
            if (unknown != null) {
                return Site.refused(fit, RejectionReason.VANILLA, unknown);
            }
        }
        SiteMode.Spot used = fit.used(spot);
        Candidate candidate = candidate(used, terrain, fit, purpose);
        VolumeSet kept = mode.keptFromVanilla(candidate, fit.anchorY, used);
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(kept, terrain.vanillaPieces(PlacementLedger.vanillaArea(kept), mode::counted),
                mode::counted);
        return near != null ? Site.refused(fit, RejectionReason.VANILLA, mode.describe(near)) : new Site(fit, null, null, candidate);
    }

    /** Counts and logs a candidate whose rooms have no arrangement; it has no place, so its own chunk decides it. */
    private Outcome refuseLayout(PlacementLedger ledger, StructureType type, int chunkX, int chunkZ) {
        ledger.markDecided(type.id(), chunkX, chunkZ);
        stats.candidate();
        stats.rejected(RejectionReason.NO_LAYOUT);
        log.candidateRejected(chunkX, chunkZ, type.id(), null, null, 0, 0, RejectionReason.NO_LAYOUT);
        return Outcome.rejected(RejectionReason.NO_LAYOUT);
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
            Placement p = outcome.placement;
            stats.approved(terrain.dimension(), p.id());
            log.candidateApproved(d.originX, d.originZ, type.id(), choice.template.id(), p.libraryRotation().label(), p.anchorX(), p.anchorZ(), p.id());
        }
        countTime(type, outcome, System.nanoTime() - start);
        return outcome;
    }

    /**
     * Every check of a large candidate after the chance roll, in their fixed order, cheap ones
     * first: dimension, biome, the reservation rules that hold at any height (external, spacing, limit),
     * vanilla pieces that count at every height, new terrain (a chunk in the save that is not
     * loaded has unknown age and counts as old, as does a population area it would write into
     * that has populated already), below a roof a chunk nearby that still populates
     * ({@link #unfinishedBeside}), the site checks (see {@link #site}), a higher-ranking
     * candidate that passes its own site checks and cannot be reserved with this one (spacing),
     * then the ledger's reservation of the whole placement with its slot.
     */
    private Outcome decide(PlanTerrain terrain, PlacementLedger ledger, List<StructureType> large, Drawn d, int areaX, int areaZ,
                           Map<String, Site> sites) {
        SiteMode.Spot spot = d.spot;
        Outcome early = rulesBeforeGround(terrain, ledger, spot, Purpose.GENERATION);
        if (early != null) {
            return early;
        }
        TemplateView view = spot.view;
        Box written = view.structureSpace().union(view.terrainChangeSpace()).bounds().offset(spot.anchorX, 0, spot.anchorZ).union(d.decidingColumns);
        String old = oldTerrain(terrain, d.decidingColumns, written, areaX, areaZ);
        if (old != null) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN, old);
        }
        String unfinished = unfinishedBeside(terrain, written);
        if (unfinished != null) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN, unfinished);
        }
        return decideSite(terrain, ledger, large, d, sites).afterSite();
    }

    /** The checks of {@link #decide} from the site checks on. */
    private Outcome decideSite(PlanTerrain terrain, PlacementLedger ledger, List<StructureType> large, Drawn d, Map<String, Site> sites) {
        SiteMode.Spot spot = d.spot;
        Site site = site(terrain, ledger, spot, Purpose.GENERATION);
        if (site.fit.foundationNeeded != null) {
            stats.foundationNeeded(site.fit.foundationNeeded);
        }
        sites.put(siteKey(d.type, d.originX, d.originZ), site);
        if (site.reason != null) {
            return Outcome.rejected(site.reason, site.detail);
        }
        Rival rival = outranking(terrain, ledger, large, d, site.candidate, sites);
        if (rival != null) {
            Drawn r = rival.drawn;
            return Outcome.rejected(RejectionReason.SPACING, "the candidate of " + r.type.id() + " made by chunk " + r.originX + " "
                    + r.originZ + " ranks higher, could stand there and the two cannot both be reserved (" + rival.reason.displayName() + ")");
        }
        return Outcome.of(ledger.reserve(site.candidate), site.fit.template(spot), site.fit.foundation);
    }

    /**
     * The checks of a large candidate made before its ground is read, in their fixed order, for
     * generation and for a test placement alike: dimension, biome, the ledger's rules that do
     * not depend on height ("external", "spacing", "limit"), then the vanilla pieces that it
     * meets at every height its placement mode could give it; in generation also the world spawn
     * point. Null when it passes them. An open spot has no columns of its own yet: of these rules only
     * dimension, limit and spawn are asked for it, its mode asks the biomes for each turn, and the
     * others are asked on the turn that was found, by {@link #site} and the ledger's reservation.
     */
    @Nullable
    private static Outcome rulesBeforeGround(Terrain terrain, PlacementLedger ledger, SiteMode.Spot spot, Purpose purpose) {
        Outcome wrongPlace = dimensionAndBiome(terrain, spot, purpose);
        if (wrongPlace != null) {
            return wrongPlace;
        }
        // At height 0 for now: only rules that hold at any height are applied to it.
        Candidate anywhere = candidate(spot, terrain, FoundSpot.at(0), purpose);
        if (spot.isOpen()) {
            return ledger.limitReached(anywhere) ? Outcome.rejected(RejectionReason.LIMIT) : purpose == Purpose.GENERATION ? nearSpawn(terrain, spot) : null;
        }
        RejectionReason geometry = ledger.refusalAtAnyHeight(anywhere);
        if (geometry != null) {
            return Outcome.rejected(geometry);
        }
        SiteMode mode = spot.mode;
        // What a piece that counts from the lowest height up refuses there, it refuses at every height.
        int lowest = mode.lowestAnchor(spot.type.spec(), spot.template);
        VolumeSet kept = mode.keptFromVanilla(candidate(spot, terrain, FoundSpot.at(lowest), purpose), lowest, spot);
        int top = terrain.buildHeight() - 1;
        List<VanillaStructureIndex.Piece> everyHeight = new ArrayList<>();
        for (VanillaStructureIndex.Piece p : terrain.vanillaPieces(PlacementLedger.vanillaArea(kept), mode::counted)) {
            if (mode.countsUpward(p, top)) {
                everyHeight.add(p);
            }
        }
        VanillaStructureIndex.Piece near = PlacementLedger.nearVanilla(kept, everyHeight, mode::counted);
        if (near != null) {
            return Outcome.rejected(RejectionReason.VANILLA, mode.describe(near));
        }
        return purpose == Purpose.GENERATION ? nearSpawn(terrain, spot) : null;
    }

    /** The refusal of world generation near the world spawn point, for a mode that keeps away from it, or null. */
    @Nullable
    private static Outcome nearSpawn(Terrain terrain, SiteMode.Spot spot) {
        int far = spot.mode.fromSpawn();
        if (far == 0) {
            return null;
        }
        int[] spawn = terrain.spawn();
        if (spawn == null) {
            return Outcome.rejected(RejectionReason.SPAWN, "the game still searches for the world spawn point");
        }
        Box around = Box.between(spawn[0] - far, 0, spawn[1] - far, spawn[0] + far, 0, spawn[1] + far);
        VolumeSet space = spot.isOpen() ? VolumeSet.of(spot.columns) : spot.view.structureSpace().offset(spot.anchorX, 0, spot.anchorZ);
        return space.sharesColumnsWith(VolumeSet.of(around))
                ? Outcome.rejected(RejectionReason.SPAWN, "within " + far + " columns of the world spawn point at " + spawn[0] + " " + spawn[1]) : null;
    }

    private void countTime(StructureType type, Outcome outcome, long nanos) {
        stats.checkTime(nanos);
        if (outcome.readSite) {
            stats.siteDecided(type.id(), outcome.placement != null, nanos);
        }
    }

    /** The refusal by the type's dimension and biome rules, or in the middle of the End; null when there is none. Every way to place a structure asks it first. */
    @Nullable
    private static Outcome dimensionAndBiome(Terrain terrain, SiteMode.Spot spot, Purpose purpose) {
        StructureTypeSpec spec = spot.type.spec();
        if (!DimensionRule.allows(spec, terrain.dimension(), terrain.dimensionType(), terrain.hasSkyLight())) {
            return Outcome.rejected(RejectionReason.DIMENSION);
        }
        TemplateView view = spot.view;
        Box own = view.structureSpace().union(view.terrainChangeSpace()).bounds().offset(spot.anchorX, 0, spot.anchorZ).union(spot.land);
        String middle = TheEnd.tooNear(terrain, own, purpose == Purpose.GENERATION);
        if (middle != null) {
            return Outcome.rejected(RejectionReason.VANILLA, middle);
        }
        return spot.isOpen() || SiteRules.biomesAllowed(terrain, spec, spot.extent, spot.anchorX, spot.anchorZ) ? null
                : Outcome.rejected(RejectionReason.BIOME);
    }

    /**
     * Why the candidate would touch old terrain, or null: a chunk under its columns that was
     * generated before the library was active or exists in the save without being loaded (its age
     * cannot be read without loading it), or a population area it would write into, other than the
     * populating one, that has populated already or whose chunk has unknown age, so its part could
     * never be written. {@code columns} and {@code written} hold what its placement mode reads
     * around it too, since a part checks that in each area it meets.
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

    /**
     * Below a roof: why the columns are too near a chunk whose population is still running around
     * this one, or null. {@link FeatureShield} was asked about its hidden lava before the placement
     * was there, so that lava could still be put into it. In a dimension with open sky the few
     * lakes and springs of such a chunk are left to the check each part makes before it is written.
     */
    @Nullable
    private static String unfinishedBeside(Terrain terrain, Box columns) {
        if (!terrain.roofed()) {
            return null;
        }
        for (ChunkPos c : terrain.populating()) {
            if (FeatureShield.lateLava(c.x, c.z).withinColumns(columns) != null) {
                return "chunk " + c.x + " " + c.z + " is still being populated and its lava can reach the structure";
            }
        }
        return null;
    }

    /** The candidate a template at an anchor makes, with its type's rules; built in parts when its type is. */
    private static Candidate candidate(SiteMode.Spot spot, Terrain terrain, FoundSpot fit, Purpose purpose) {
        StructureTypeSpec spec = spot.type.spec();
        Template template = fit.template(spot);
        TemplateView view = template.view(spot.rotation);
        int anchorX = spot.anchorX;
        int anchorY = fit.anchorY;
        int anchorZ = spot.anchorZ;
        Candidate candidate = new Candidate(spot.type.id(), template.id(), terrain.dimension(), anchorX, anchorY, anchorZ, spot.rotation,
                view.structureSpace().offset(anchorX, anchorY, anchorZ),
                view.terrainChangeSpace().offset(anchorX, anchorY, anchorZ).union(fit.reserved),
                view.accessRoutesAt(anchorX, anchorY, anchorZ), view.accessSupport().offset(anchorX, anchorY, anchorZ),
                spacingRule(spec), purpose.test,
                OccurrenceLimit.of(spec.occurrenceLimit(), spec.limitScope() == StructureTypeSpec.LimitScope.SAVE))
                .withBuildRecord(fit.foundation.volume(), template.identity());
        if (purpose.requestKey != null) {
            Box whole = view.whole();
            candidate = candidate.requested(purpose.requestKey, view.markersAt(anchorX, anchorY, anchorZ),
                    new BlockPos(anchorX + whole.maxX(), anchorY + whole.maxY(), anchorZ + whole.maxZ()));
        }
        if (!terrain.hasSkyLight()) {
            candidate = candidate.withoutSkyLight();
        }
        return spot.mode.withSettings(candidate.withWork(fit.work, fit.way).withSlope(spot.type.slopeWidth()).withAssembly(template.assembly()), spot.type, fit);
    }

    Outcome evaluate(Terrain terrain, PlacementLedger ledger, int chunkX, int chunkZ, StructureType type) {
        // A large or underground type is planned once and built in parts, never in one step here.
        if (!rules.mayPlace(type) || type.builtInParts()) {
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
            SiteMode mode = SiteMode.of(type, terrain);
            choice = Choice.draw(mode, type, chunkX, chunkZ, random);
            outcome = checkAndReserve(terrain, ledger, new SiteMode.Spot(mode, type, choice.template, choice.rotation, choice.anchorX, choice.anchorZ,
                    choice.heightStart, false), Purpose.GENERATION);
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
        countTime(type, outcome, System.nanoTime() - start);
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
        /** Where in its type's range of heights the search starts; 0 for a type whose height follows from the ground. */
        final int heightStart;
        /** The turns an open spot is tried in, {@link #rotation} first; empty for a spot that is not open. */
        final List<Rotation> turns;

        private Choice(Template template, Rotation rotation, int anchorX, int anchorZ, int heightStart, List<Rotation> turns) {
            this.turns = turns;
            this.template = template;
            this.rotation = rotation;
            this.anchorX = anchorX;
            this.anchorZ = anchorZ;
            this.heightStart = heightStart;
        }

        static Choice draw(SiteMode mode, StructureType type, int chunkX, int chunkZ, Random random) {
            Template template = chooseTemplate(type, random, null);
            Rotation rotation = chooseRotation(type, random);
            Box extentAtOrigin = template.view(rotation).extent();
            int[] xs = SiteRules.anchorRange(chunkX, extentAtOrigin.minX(), extentAtOrigin.maxX());
            int[] zs = SiteRules.anchorRange(chunkZ, extentAtOrigin.minZ(), extentAtOrigin.maxZ());
            int anchorX = xs[1] >= xs[0] ? xs[0] + random.nextInt(xs[1] - xs[0] + 1) : 0;
            int anchorZ = zs[1] >= zs[0] ? zs[0] + random.nextInt(zs[1] - zs[0] + 1) : 0;
            return new Choice(template, rotation, anchorX, anchorZ, heightStart(mode, type, template, random), Collections.emptyList());
        }

        /**
         * The choices of a large candidate of a chunk: template and rotation as {@link #draw}
         * draws them, then anchor columns that put the rotated extent's lowest corner in the
         * chunk's population area, from where the extent reaches east and south; for a type
         * with a range of heights then the height its search starts at.
         *
         * @param within columns that the extent of random rooms must have one of, or null
         * @return null when random rooms have no arrangement or lie outside {@code within}
         */
        @Nullable
        static Choice drawPlanned(SiteMode mode, StructureType type, int chunkX, int chunkZ, Random random, @Nullable Box within) {
            LoadedRooms rooms = type.rooms();
            long layoutSeed = rooms == null ? 0 : random.nextLong();
            Template template = rooms == null ? chooseTemplate(type, random, null) : null;
            Box bounds = rooms == null ? null : rooms.bounds(layoutSeed);
            if (rooms != null && bounds == null) {
                return null;
            }
            Rotation rotation = chooseRotation(type, random);
            int cornerX = Box.populationAreaMin(chunkX) + random.nextInt(Box.POPULATION_AREA_SIZE);
            int cornerZ = Box.populationAreaMin(chunkZ) + random.nextInt(Box.POPULATION_AREA_SIZE);
            if (rooms != null) {
                boolean swapped = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.CLOCKWISE_270;
                // The extent begins at the corner; the files can begin before it.
                Box most = Box.between(cornerX - type.emptyEdge(), 0, cornerZ - type.emptyEdge(),
                        cornerX + (swapped ? bounds.sizeZ() : bounds.sizeX()) - 1, 0, cornerZ + (swapped ? bounds.sizeX() : bounds.sizeZ()) - 1);
                if (within != null && !most.sharesColumnsWith(within)) {
                    return null;
                }
                template = rooms.template(layoutSeed);
            }
            Box extentAtOrigin = template.view(rotation).extent();
            int anchorX = cornerX - extentAtOrigin.minX();
            int anchorZ = cornerZ - extentAtOrigin.minZ();
            return new Choice(template, rotation, anchorX, anchorZ, heightStart(mode, type, template, random),
                    openTurns(mode, type, rotation, random));
        }
    }

    /** The turns an open spot of the mode is tried in, {@link SiteMode.Spot#turns}; empty when its spots are not open. */
    private static List<Rotation> openTurns(SiteMode mode, StructureType type, Rotation drawn, Random random) {
        return mode.findsTurn() ? turnOrder(type, drawn, random) : mode.findsLength() ? Collections.singletonList(drawn) : Collections.emptyList();
    }

    /** The allowed turns in a seeded order that begins with the one already drawn. */
    private static List<Rotation> turnOrder(StructureType type, Rotation first, Random random) {
        List<Rotation> order = new ArrayList<>(type.rotations());
        order.sort(null);
        order.remove(first);
        Collections.shuffle(order, random);
        order.add(0, first);
        return order;
    }

    /**
     * Test-places a structure type with its anchor columns at the given spot. Every rule of
     * generation applies except the chance roll; the height comes from the ground as in
     * generation. A placement is recorded as a test and built at once. The statistics do not count
     * a test placement. This method never loads chunks.
     *
     * @param rotation   the rotation to use, or null to draw one as generation draws it
     * @param layoutSeed the seed that random rooms are arranged by, or null to draw one from the spot
     */
    public TestPlacement testPlace(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ,
                                   @Nullable Rotation rotation, boolean anySize, @Nullable Long layoutSeed) {
        return testPlace(world, ledger, type, anchorX, anchorZ, rotation, Purpose.test(anySize, layoutSeed));
    }

    private TestPlacement testPlace(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation,
                                    Purpose purpose) {
        rules.check(world);
        Outcome outcome = evaluateTest(new WorldTerrain(world, newTerrain, vanilla, preview), ledger, type, anchorX, anchorZ, rotation, purpose);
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
    static String notPlaceable(StructureType type, List<String> against, @Nullable Rotation rotation, Purpose purpose) {
        if (purpose.layoutSeed != null && against.isEmpty() && type.rooms() == null) {
            return "structure type " + type.id() + " has no random rooms, so a seed changes nothing";
        }
        return notPlaceable(type, against, rotation);
    }

    /** As {@link #notPlaceable(StructureType, List, Rotation, Purpose)} for a request. */
    @Nullable
    static String notPlaceable(StructureType type, List<String> against, @Nullable Rotation rotation) {
        if (!against.isEmpty()) {
            return "structure type " + type.id() + " is disabled: " + String.join("; ", against);
        }
        if (rotation != null && !type.rotations().contains(rotation)) {
            return "rotation " + rotation.label() + " is not allowed for " + type.id() + "; allowed: " + allowedRotations(type);
        }
        return null;
    }

    /** A test placement up to its reservation. */
    Outcome evaluateTest(Terrain terrain, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation) {
        return evaluateTest(terrain, ledger, type, anchorX, anchorZ, rotation, Purpose.TEST);
    }

    Outcome evaluateTest(Terrain terrain, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, @Nullable Rotation rotation,
                         Purpose purpose) {
        String notPlaceable = notPlaceable(type, rules.against(type), rotation, purpose);
        return notPlaceable != null ? Outcome.notAttempted(notPlaceable) : evaluateAt(terrain, ledger, type, anchorX, anchorZ, rotation, purpose);
    }

    /**
     * Decides a mod's request under a key not used before in the dimension, up to its reservation,
     * for an enabled type and a rotation it allows. Land that players have seen and a spot with a
     * block that saves data are refused too. Loads no chunk. The statistics count it like a
     * candidate of world generation, once its chunks are there.
     */
    Outcome decideRequest(World world, PlacementLedger ledger, StructureType type, int anchorX, int anchorZ, Rotation rotation, String key) {
        return evaluateRequest(new WorldTerrain(world, newTerrain, vanilla, preview), RequestedLand.of(world, visited), ledger, type, anchorX, anchorZ, rotation, key);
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
            countTime(type, outcome, System.nanoTime() - start);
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
        Template template = chooseTemplate(type, random, purpose.layoutSeed);
        if (template == null) {
            return Outcome.rejected(RejectionReason.NO_LAYOUT, "the rooms could not be arranged for this seed");
        }
        Rotation chosen = chooseRotation(type, random);
        if (rotation != null) {
            chosen = rotation;
        }
        SiteMode mode = SiteMode.of(type, terrain);
        int heightStart = heightStart(mode, type, template, random);
        // The length of a bridge is not known yet; it is asked again once the site is found.
        Outcome tooBig = mode.findsLength() ? null : tooBig(template, 0, purpose);
        if (tooBig != null) {
            return tooBig;
        }
        // Whoever asks for a rotation gets that one and no other.
        boolean open = mode.findsTurn() || mode.findsLength();
        List<Rotation> turns = rotation == null && open ? openTurns(mode, type, chosen, random) : Collections.singletonList(chosen);
        RequiredChunks needed = NeededChunks.of(type, anchorX, anchorZ, turns, mode);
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
        SiteMode.Spot spot = new SiteMode.Spot(mode, type, template, chosen, anchorX, anchorZ, heightStart, false);
        return checkAndReserve(terrain, ledger, open ? spot.open(turns, false) : spot, purpose);
    }

    /**
     * Every check after the chance roll of a placement whose land is all there, in their fixed
     * order, then the ledger's reservation. A type built in parts is checked in the order
     * generation decides it.
     */
    private static Outcome checkAndReserve(Terrain terrain, PlacementLedger ledger, SiteMode.Spot spot, Purpose purpose) {
        Outcome early = spot.type.builtInParts() ? rulesBeforeGround(terrain, ledger, spot, purpose) : dimensionAndBiome(terrain, spot, purpose);
        if (early != null) {
            return early;
        }
        if (!allNewTerrain(terrain, spot.land)) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN);
        }
        String unfinished = unfinishedBeside(terrain, spot.land);
        if (unfinished != null) {
            return Outcome.rejected(RejectionReason.OLD_TERRAIN, unfinished);
        }
        Outcome seen = seenByPlayers(spot.extent, purpose);
        if (seen != null) {
            return seen;
        }
        return checkSiteAndReserve(terrain, ledger, spot, purpose).afterSite();
    }

    /** The checks of {@link #checkAndReserve} from the site checks on. */
    private static Outcome checkSiteAndReserve(Terrain terrain, PlacementLedger ledger, SiteMode.Spot spot, Purpose purpose) {
        Site site = site(terrain, ledger, spot, purpose);
        if (site.reason != null) {
            return Outcome.rejected(site.reason, site.detail);
        }
        // What is dug and added beside the template is known only now.
        Box beside = site.fit.work.bounds();
        Outcome seen = beside == null ? null : seenByPlayers(beside, purpose);
        if (seen != null) {
            return seen;
        }
        Outcome tooBig = tooBig(site.fit.used(spot).template, purpose.limited ? site.fit.blocksBeside(spot) : 0, purpose);
        if (tooBig != null) {
            return tooBig;
        }
        Outcome occupied = occupied(site.candidate, purpose);
        return occupied != null ? occupied : Outcome.of(ledger.reserve(site.candidate), site.fit.template(spot), site.fit.foundation);
    }

    /** For a placement built in one step, the refusal when it writes too many blocks, those beside the template included; otherwise null. */
    @Nullable
    private static Outcome tooBig(Template template, long beside, Purpose purpose) {
        String why = purpose.limited ? StructureType.tooBigForRequest(template, beside) : null;
        return why == null ? null : Outcome.rejected(RejectionReason.TOO_BIG, why);
    }

    /** The seeded height a search starts at; draws nothing for a type whose height follows from the ground. */
    private static int heightStart(SiteMode mode, StructureType type, Template template, Random random) {
        int heights = mode.heights(type.spec(), template);
        return heights > 0 ? random.nextInt(heights) : 0;
    }

    /**
     * One of the type's templates, or random rooms arranged by a seed drawn here.
     *
     * @param layoutSeed the seed for random rooms instead of the drawn one, or null
     * @return null when the seed gives no arrangement of the rooms
     */
    @Nullable
    private static Template chooseTemplate(StructureType type, Random random, @Nullable Long layoutSeed) {
        if (type.rooms() != null) {
            long drawn = random.nextLong();
            return type.rooms().template(layoutSeed == null ? drawn : layoutSeed);
        }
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

    /** The planning seed of a chunk and structure type: the same for the same world seed, chunk and type. */
    static long seed(long worldSeed, int chunkX, int chunkZ, ResourceLocation type) {
        long h = worldSeed;
        h ^= chunkX * 341873128712L;
        h ^= chunkZ * 132897987541L;
        h ^= type.toString().hashCode() * 0x9E3779B97F4A7C15L;
        return h;
    }
}
