package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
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
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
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
            case CAVE_FLOOR:
                return FloorMode.CAVE;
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
        /** The columns that must be new terrain, see {@link SiteMode#columns}. */
        final Box columns;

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
            this.columns = columns(extent, spaceAtZero(), mode.around(type.spec()));
        }

        /** The boxes of the structure space with the anchor at height 0. */
        List<Box> spaceAtZero() {
            return view.structureSpace().offset(anchorX, 0, anchorZ).boxes();
        }
    }

    /** What the rules of a mode answer for a spot: a height with what is filled below the template, or a reason with its detail. */
    static final class Fit {
        final int anchorY;
        final Foundation foundation;
        /** What an island keeps of its spot; null for any other mode. */
        @Nullable
        final IslandRecord island;
        /** The space reserved for the fill below the template: exactly a foundation's, and boxes around an island's. */
        final VolumeSet below;
        /** The deepest foundation the ground needs, -1 when a column has no ground within reach, null when no foundation was looked for. */
        @Nullable
        final Integer foundationNeeded;
        @Nullable
        final RejectionReason reason;
        @Nullable
        final String detail;

        private Fit(int anchorY, Foundation foundation, @Nullable IslandRecord island, VolumeSet below, @Nullable Integer foundationNeeded,
                    @Nullable RejectionReason reason, @Nullable String detail) {
            this.anchorY = anchorY;
            this.foundation = foundation;
            this.island = island;
            this.below = below;
            this.foundationNeeded = foundationNeeded;
            this.reason = reason;
            this.detail = detail;
        }

        /** How many blocks a build at the spot writes below the template: its foundation, or the fill of its island. */
        long blocksBelow(Spot spot) {
            if (island == null) {
                return below.size();
            }
            long[] cells = new long[1];
            BuiltBlocks.fill(island, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.columns, column -> cells[0] += column.sizeY());
            return cells[0];
        }

        static Fit at(int anchorY) {
            return new Fit(anchorY, Foundation.NONE, null, VolumeSet.empty(), null, null, null);
        }

        static Fit at(int anchorY, Foundation foundation) {
            return new Fit(anchorY, foundation, null, foundation.volume(), foundation.deepest(), null, null);
        }

        static Fit at(int anchorY, IslandRecord island, VolumeSet fill) {
            return new Fit(anchorY, Foundation.NONE, island, fill, null, null, null);
        }

        static Fit refused(RejectionReason reason, @Nullable String detail) {
            return new Fit(0, Foundation.NONE, null, VolumeSet.empty(), null, reason, detail);
        }

        /** Refused by the foundation rules, after the foundation was worked out. */
        static Fit refused(RejectionReason reason, int foundationNeeded) {
            return refused(reason, null, foundationNeeded);
        }

        static Fit refused(RejectionReason reason, @Nullable String detail, @Nullable Integer foundationNeeded) {
            return new Fit(0, Foundation.NONE, null, VolumeSet.empty(), foundationNeeded, reason, detail);
        }
    }

    /** The columns around the structure space whose land the type needs too. */
    abstract int around(StructureTypeSpec spec);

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

    /** The site rules: the anchor height and what is filled below the template at the spot, or why it does not fit. */
    abstract Fit fit(Terrain terrain, Spot spot);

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
    abstract Candidate withSettings(Candidate candidate, StructureType type, Fit fit);

    /**
     * Whether the land under one part still fits, before the part is written. It asks the
     * settings the placement was approved with, not the type's present ones.
     *
     * @param columns the columns of {@link #columns} inside the part's area
     */
    abstract PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area);

    /** The refusal when the chunk cannot be read, or null when it can. */
    @Nullable
    static Fit unreadable(Terrain terrain, int chunkX, int chunkZ) {
        return unreadable(terrain.readable(chunkX, chunkZ), chunkX, chunkZ);
    }

    /** The refusal for the reason a chunk cannot be read, or null when there is none. */
    @Nullable
    static Fit unreadable(@Nullable String why, int chunkX, int chunkZ) {
        return why == null ? null : Fit.refused(why.equals(RejectionReason.OLD_TERRAIN.displayName()) ? RejectionReason.OLD_TERRAIN : RejectionReason.TERRAIN,
                "chunk " + chunkX + " " + chunkZ + ": " + why);
    }

    /**
     * Reads the corner chunks in full, for a mode that needs only the surface of the others: that makes
     * every vanilla structure known that starts up to 8 chunks from the columns, which span at most 9
     * chunks. The refusal when one cannot be read, or null.
     */
    @Nullable
    static Fit cornersInFull(Terrain terrain, Box columns) {
        for (int[] chunk : corners(columns)) {
            Fit unreadable = unreadable(terrain.readable(chunk[0], chunk[1]), chunk[0], chunk[1]);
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
