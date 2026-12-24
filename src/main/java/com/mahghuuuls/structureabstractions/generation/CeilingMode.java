package com.mahghuuuls.structureabstractions.generation;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.AirSettings;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * Hanging from the ceiling of a cave. Every column with a block in the highest layer touches
 * natural rock; every column of the structure space is free, down to the free distance below the
 * structure; and no liquid lies in the structure or beside it.
 */
final class CeilingMode extends SiteMode {

    static final CeilingMode INSTANCE = new CeilingMode();

    /** The distance a liquid keeps from the structure. */
    private static final int MARGIN = 1;

    private CeilingMode() {
    }

    @Override
    int around(StructureTypeSpec spec) {
        return MARGIN;
    }

    @Override
    int around(Placement placement) {
        return MARGIN;
    }

    @Override
    int heights(StructureTypeSpec spec, Template template) {
        return Math.max(0, spec.ceilingMaxY() - template.sizeY() + 1 - spec.ceilingMinY() + 1);
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return spec.ceilingMinY();
    }

    /** What a structure asks of its columns, relative to its anchor. */
    private static final class Shape {
        /** No column of the structure space. */
        private static final int EMPTY = -1;
        private final Box extent;
        /** The highest layer of the structure space in each column of the extent, by x and then z. */
        private final int[] top;
        private final boolean[] touches;
        /** The highest and the lowest layer of the whole structure space. */
        final int highest;
        final int lowest;
        final int free;

        Shape(TemplateView view, int free) {
            this.extent = view.extent();
            this.free = free;
            this.highest = view.structureSpace().bounds().maxY();
            this.lowest = view.structureSpace().bounds().minY();
            this.top = new int[extent.sizeX() * extent.sizeZ()];
            this.touches = new boolean[top.length];
            Arrays.fill(top, EMPTY);
            for (Box b : view.structureSpace().boxes()) {
                for (int x = b.minX(); x <= b.maxX(); x++) {
                    for (int z = b.minZ(); z <= b.maxZ(); z++) {
                        top[index(x, z)] = Math.max(top[index(x, z)], b.maxY());
                    }
                }
            }
            for (int[] column : view.highestLayer()) {
                touches[index(column[0], column[1])] = true;
            }
        }

        private int index(int x, int z) {
            return (x - extent.minX()) * extent.sizeZ() + z - extent.minZ();
        }

        /** Whether the structure has no space in the column. */
        boolean empty(int x, int z) {
            return top[index(x, z)] == EMPTY;
        }

        /** What is wrong with a column when the anchor lies at the height, or null; a liquid is asked separately. */
        @Nullable
        String wrong(OpenSpace.Column column, int x, int z, int anchorY) {
            int above = anchorY + top[index(x, z)];
            if (touches[index(x, z)] && !column.rock(above + 1)) {
                return "has no natural rock at y " + (above + 1) + " to hang from";
            }
            if (!column.open(lowestFree(anchorY) - 1, above)) {
                return "is not free from the ceiling to " + free + " blocks below the structure";
            }
            return column.looseAbove(above, above) ? "has loose ground above it that falls into the structure" : null;
        }

        /** The first liquid of a column between the free distance and the ceiling, or {@link OpenSpace#NONE}. */
        int liquid(OpenSpace.Column column, int x, int z, int anchorY) {
            return column.liquid(lowestFree(anchorY), anchorY + top[index(x, z)]);
        }

        private int lowestFree(int anchorY) {
            return anchorY + lowest - free;
        }
    }

    private static OpenSpace space(Terrain terrain, Shape shape, int lowestAnchor, int highestAnchor) {
        return new OpenSpace(terrain::cell, false, shape.lowestFree(lowestAnchor) - 1, highestAnchor + shape.highest + MARGIN, terrain.usableHeight() - 1);
    }

    /** Every anchor height is tried from the seeded start upward and then from the lowest; all columns are asked first, for all heights that are left. */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        int lowest = spec.ceilingMinY();
        // The rock above the structure lies in the land too.
        int highest = Math.min(spec.ceilingMaxY(), terrain.usableHeight() - 2) - spot.template.sizeY() + 1;
        if (highest < lowest) {
            return FoundSpot.refused(RejectionReason.INVALID, "between y " + lowest + " and " + spec.ceilingMaxY()
                    + " the structure does not fit under a ceiling in this dimension, which ends at y " + terrain.usableHeight());
        }
        Shape shape = new Shape(spot.view, spec.ceilingFreeDistance());
        OpenSpace land = space(terrain, shape, lowest, highest);
        HeightSearch search = new HeightSearch(lowest, highest, spot.heightStart);
        Map<Integer, String> wet = new HashMap<>();
        for (int[] chunk : cornersFirst(spot.extent)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            for (int x = Math.max(spot.extent.minX(), chunk[0] << 4); x <= Math.min(spot.extent.maxX(), (chunk[0] << 4) + 15); x++) {
                for (int z = Math.max(spot.extent.minZ(), chunk[1] << 4); z <= Math.min(spot.extent.maxZ(), (chunk[1] << 4) + 15); z++) {
                    int dx = x - spot.anchorX;
                    int dz = z - spot.anchorZ;
                    if (shape.empty(dx, dz)) {
                        continue;
                    }
                    OpenSpace.Column column = land.column(x, z);
                    for (int y = search.lowestLeft(); y != HeightSearch.NONE; y = search.leftFrom(y + 1)) {
                        String wrong = shape.wrong(column, dx, dz, y);
                        if (wrong != null) {
                            search.drop(y, "the column at " + x + " " + z + " " + wrong);
                            continue;
                        }
                        int liquid = shape.liquid(column, dx, dz, y);
                        if (liquid != OpenSpace.NONE) {
                            wet.putIfAbsent(y, "y " + y + ": a liquid at " + x + " " + liquid + " " + z);
                        }
                    }
                    if (search.lowestLeft() == HeightSearch.NONE) {
                        return FoundSpot.refused(RejectionReason.TERRAIN, search.whyNotAtStart());
                    }
                }
            }
        }
        // The columns around the structure are asked for liquids only.
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        String liquid = null;
        for (int y = search.first(); y != HeightSearch.NONE; y = search.after(y)) {
            String here = wet.get(y);
            if (here == null) {
                String beside = land.liquidIn(spot.view.structureSpace().offset(spot.anchorX, y, spot.anchorZ).boxes(), MARGIN, MARGIN, spot.columns);
                here = beside == null ? null : "y " + y + ": " + beside;
            }
            if (here != null) {
                liquid = liquid == null ? here : liquid;
                continue;
            }
            if (SurfaceMode.ownEntrancesOpen(terrain, spot.template, spot.view, spot.rotation, spot.anchorX, y, spot.anchorZ)) {
                return FoundSpot.at(y);
            }
            search.drop(y, "an entrance route of the structure is blocked");
        }
        return liquid != null ? FoundSpot.refused(RejectionReason.LIQUID, liquid) : FoundSpot.refused(RejectionReason.TERRAIN, search.whyNotAtStart());
    }

    /** It meets a vanilla piece as any structure in a cave does. */
    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return FloorMode.CAVE.counted(piece);
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return FloorMode.CAVE.countsUpward(piece, top);
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return FloorMode.CAVE.describe(piece);
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return PlacementLedger.vanillaSpace(candidate);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot found) {
        StructureTypeSpec spec = type.spec();
        return candidate.ceiling(new AirSettings(spec.ceilingMinY(), spec.ceilingMaxY(), spec.ceilingFreeDistance()));
    }

    /** Each column by itself, at the height the placement got. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        TemplateView view = template.view(p.libraryRotation());
        Shape shape = new Shape(view, p.air().freeDistance());
        OpenSpace land = space(terrain, shape, p.anchorY(), p.anchorY());
        Box own = view.extent().offset(p.anchorX(), 0, p.anchorZ()).withinColumns(columns);
        if (own != null) {
            for (int x = own.minX(); x <= own.maxX(); x++) {
                for (int z = own.minZ(); z <= own.maxZ(); z++) {
                    int dx = x - p.anchorX();
                    int dz = z - p.anchorZ();
                    if (shape.empty(dx, dz)) {
                        continue;
                    }
                    OpenSpace.Column column = land.column(x, z);
                    String wrong = shape.wrong(column, dx, dz, p.anchorY());
                    if (wrong != null) {
                        return PartBuilder.Check.fail("ground changed", "the column at " + x + " " + z + " " + wrong + " at anchor y " + p.anchorY());
                    }
                    int liquid = shape.liquid(column, dx, dz, p.anchorY());
                    if (liquid != OpenSpace.NONE) {
                        return PartBuilder.Check.fail("ground changed", "a liquid at " + x + " " + liquid + " " + z + " is in or below the structure");
                    }
                }
            }
        }
        List<Box> space = p.structureSpace().boxes();
        String liquid = land.liquidIn(space, MARGIN, MARGIN, columns);
        return liquid == null ? PartBuilder.Check.pass() : PartBuilder.Check.fail("ground changed", liquid + " is in or beside the structure");
    }
}
