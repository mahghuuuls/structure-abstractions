package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * What a placement mode decides about a site: which land it reads, at which heights it may
 * stand, whether a spot fits, how a vanilla structure piece counts, and whether the world still
 * fits when a part is written. The order of all checks is the {@link CandidatePlanner}'s and is
 * the same for every mode; what a mode keeps free from other placements is the ledger's.
 */
abstract class SiteMode {

    /** The rules of the type's placement mode in the land. */
    static SiteMode of(StructureType type, Terrain terrain) {
        return of(type.spec().placementMode(), terrain);
    }

    static SiteMode of(StructureTypeSpec.PlacementMode mode, Terrain terrain) {
        switch (mode) {
            case SURFACE:
                // Below a roof the height map tells nothing about the ground.
                return terrain.roofed() ? FloorMode.GROUND : SurfaceMode.INSTANCE;
            case UNDERGROUND:
                return UndergroundMode.INSTANCE;
            case SKY:
                return SkyMode.INSTANCE;
            case ISLAND:
                return IslandMode.INSTANCE;
            case SHIP:
                return ShipMode.INSTANCE;
            case COAST:
                return CoastMode.INSTANCE;
            case MOUNTAIN_SIDE:
                return MountainSideMode.INSTANCE;
            case BRIDGE:
                return BridgeMode.INSTANCE;
            case CAVE_FLOOR:
                return FloorMode.CAVE;
            case CEILING:
                return CeilingMode.INSTANCE;
            default:
                throw new IllegalArgumentException("no site rules for placement mode " + mode);
        }
    }

    /** One spot a type is tried at: a template in a rotation with its anchor columns. */
    static final class Spot {
        final SiteMode mode;
        final StructureType type;
        final Template template;
        final Rotation rotation;
        final TemplateView view;
        final int anchorX;
        final int anchorZ;
        /** Where in the type's range of heights the search starts; 0 for a type without a range. */
        final int heightStart;
        /**
         * True when the spot is planned before all its land exists. Each chunk then costs time to
         * read, so the first column that does not fit ends the check. Otherwise a liquid anywhere
         * is named before uneven ground.
         */
        final boolean ahead;
        /** The columns the template covers. */
        final Box extent;
        /** The columns whose land the mode's rules read, see {@link SiteMode#columns}; for an open spot those of every turn. */
        final Box columns;
        /** The {@link #columns} and those that a slope beside the structure can lie in: all that must be new terrain. */
        final Box land;
        /**
         * For an open spot, one whose turn or length the mode finds from the land, the spot in each turn it may take,
         * in the order they are tried, in its longest form; empty for any other. {@link FoundSpot#used} is the one that was taken.
         */
        final List<Spot> turns;

        Spot(SiteMode mode, StructureType type, Template template, Rotation rotation, int anchorX, int anchorZ, int heightStart, boolean ahead) {
            this.mode = mode;
            this.type = type;
            this.template = template;
            this.rotation = rotation;
            this.view = template.view(rotation);
            this.anchorX = anchorX;
            this.anchorZ = anchorZ;
            this.heightStart = heightStart;
            this.ahead = ahead;
            this.extent = view.extent().offset(anchorX, 0, anchorZ);
            this.columns = mode.columns(type.spec(), view, anchorX, anchorZ);
            this.land = SoftSlope.columns(type, view, anchorX, anchorZ, columns);
            this.turns = Collections.emptyList();
        }

        private Spot(List<Spot> turns) {
            Spot first = turns.get(0);
            this.mode = first.mode;
            this.type = first.type;
            this.template = first.template;
            this.rotation = first.rotation;
            this.view = first.view;
            this.anchorX = first.anchorX;
            this.anchorZ = first.anchorZ;
            this.heightStart = first.heightStart;
            this.ahead = first.ahead;
            Box extents = first.extent;
            Box all = first.columns;
            for (Spot turn : turns) {
                extents = extents.union(turn.extent);
                all = all.union(turn.columns);
            }
            this.extent = extents;
            this.columns = all;
            this.land = all;
            this.turns = Collections.unmodifiableList(turns);
        }

        /** This spot in each of the turns, with its anchor columns or, for {@code sameCorner}, with the lowest corner of its extent where it is. */
        Spot open(List<Rotation> order, boolean sameCorner) {
            List<Spot> all = new ArrayList<>();
            for (Rotation turn : order) {
                Box own = template.view(turn).extent();
                all.add(new Spot(mode, type, template, turn, sameCorner ? extent.minX() - own.minX() : anchorX,
                        sameCorner ? extent.minZ() - own.minZ() : anchorZ, heightStart, ahead));
            }
            return new Spot(all);
        }

        /** Whether the turn or the length is found from the land: the columns that will be used are not known before the site rules. */
        boolean isOpen() {
            return !turns.isEmpty();
        }

        /** The boxes of the structure space with the anchor at height 0. */
        List<Box> spaceAtZero() {
            return view.structureSpace().offset(anchorX, 0, anchorZ).boxes();
        }
    }

    /** Whether the mode finds the turn from the land, so that its spots are open ({@link Spot#turns}). */
    boolean findsTurn() {
        return false;
    }

    /** Whether the mode finds the length from the land; its spots are open then too, in the one turn that was drawn. */
    boolean findsLength() {
        return false;
    }

    /** The columns around the structure space whose land the type needs too. */
    abstract int around(StructureTypeSpec spec);

    /** How far the columns of {@link #columns(StructureTypeSpec, TemplateView, int, int)} can reach past the extent. */
    int reach(StructureTypeSpec spec) {
        return around(spec);
    }

    /** The columns whose land a turned template at an anchor needs: its extent and what the mode reads outside it. */
    Box columns(StructureTypeSpec spec, TemplateView view, int anchorX, int anchorZ) {
        return columns(view.extent().offset(anchorX, 0, anchorZ), view.structureSpace().offset(anchorX, 0, anchorZ).boxes(), around(spec));
    }

    /** The columns a placement needs, with the settings it was approved with. */
    Box columns(Placement p, TemplateView view) {
        return columns(view.extent().offset(p.anchorX(), 0, p.anchorZ()), p.structureSpace().boxes(), around(p));
    }

    /** {@link #around(StructureTypeSpec)} with the settings the placement was approved with. */
    abstract int around(Placement placement);

    /**
     * The columns whose land a placement needs: the extent, and the columns {@code around} the structure space.
     *
     * @param space the boxes of the structure space, at any height
     */
    static Box columns(Box extent, List<Box> space, int around) {
        return around == 0 ? extent : extent.union(UndergroundFit.shellColumns(space, around));
    }

    /** The number of anchor heights the type's range gives a template; 0 when the height follows from the ground. */
    abstract int heights(StructureTypeSpec spec, Template template);

    /** The lowest height the anchor could get. */
    abstract int lowestAnchor(StructureTypeSpec spec, Template template);

    /** The site rules: the anchor height and what is filled beside the template at the spot, or why it does not fit. */
    abstract FoundSpot fit(Terrain terrain, Spot spot);

    /** As {@link #fit(Terrain, Spot)}, for a mode that also picks a course through the land and must know what others hold there. */
    FoundSpot fit(Terrain terrain, Spot spot, WaySearch.Taken taken) {
        return fit(terrain, spot);
    }

    /** The box a vanilla structure piece counts with, or null when it does not count. */
    @Nullable
    abstract Box counted(VanillaStructureIndex.Piece piece);

    /** True when a piece that refuses the lowest anchor height refuses every higher one too. */
    abstract boolean countsUpward(VanillaStructureIndex.Piece piece, int top);

    /** The piece as the logs name it for this mode. */
    abstract String describe(VanillaStructureIndex.Piece piece);

    /** The columns world generation keeps free between a structure space and the world spawn point; 0 when the mode has no such rule. */
    int fromSpawn() {
        return 0;
    }

    /** The space of a candidate at the spot and height that keeps the margin from vanilla structures. */
    abstract VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot);

    /** The candidate with the settings that the checks of its parts ask for later, and what those need of the fit. */
    abstract Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit);

    /**
     * Whether the land under one part still fits, before the part is written. It asks the
     * settings the placement was approved with, not the type's present ones.
     *
     * @param columns the columns of {@link #columns} inside the part's area
     */
    abstract PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area);

    /** The refusal when the chunk cannot be read, or null when it can. */
    @Nullable
    static FoundSpot unreadable(Terrain terrain, int chunkX, int chunkZ) {
        return unreadable(terrain.readable(chunkX, chunkZ), chunkX, chunkZ);
    }

    /** The refusal for the reason a chunk cannot be read, or null when there is none. */
    @Nullable
    static FoundSpot unreadable(@Nullable String why, int chunkX, int chunkZ) {
        return why == null ? null : FoundSpot.refused(why.equals(RejectionReason.OLD_TERRAIN.displayName()) ? RejectionReason.OLD_TERRAIN : RejectionReason.TERRAIN,
                "chunk " + chunkX + " " + chunkZ + ": " + why);
    }

    /**
     * Reads the corner chunks in full, for a mode that needs only the surface of the others: that makes
     * every vanilla structure known that starts up to 8 chunks from the columns, which span at most 9
     * chunks. The refusal when one cannot be read, or null.
     */
    @Nullable
    static FoundSpot cornersInFull(Terrain terrain, Box columns) {
        for (int[] chunk : corners(columns)) {
            FoundSpot unreadable = unreadable(terrain.readable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        return null;
    }

    /** The four corner chunks under the columns; narrow columns name one more than once. */
    static int[][] corners(Box columns) {
        int x0 = columns.minX() >> 4;
        int x1 = columns.maxX() >> 4;
        int z0 = columns.minZ() >> 4;
        int z1 = columns.maxZ() >> 4;
        return new int[][] {{x0, z0}, {x1, z1}, {x1, z0}, {x0, z1}};
    }

    /** The chunks under the columns, the four corner chunks first, so a corner that does not fit stops the check early. */
    static List<int[]> cornersFirst(Box columns) {
        List<int[]> order = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int[] c : corners(columns)) {
            if (seen.add(chunkKey(c[0], c[1]))) {
                order.add(c);
            }
        }
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                if (seen.add(chunkKey(cx, cz))) {
                    order.add(new int[] {cx, cz});
                }
            }
        }
        return order;
    }

    private static long chunkKey(int x, int z) {
        return (long) x << 32 ^ (z & 0xFFFFFFFFL);
    }
}
