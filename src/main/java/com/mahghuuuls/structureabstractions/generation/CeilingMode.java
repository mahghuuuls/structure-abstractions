package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.AirSettings;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

/**
 * Hanging from the ceiling of a cave. Every column with a block in the highest layer has natural
 * rock at most the ground variation above it, and the gap is filled as a foundation fills one
 * below; every column of the structure space is free, down to the free distance below the
 * structure; and no liquid lies in the structure or beside it, or in the gap.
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
        /** The largest gap between the highest layer and the ceiling. */
        final int variation;
        /** The highest y at which the land can hold the ceiling. */
        private final int highestRoof;
        private final TemplateView view;

        Shape(TemplateView view, int free, int variation, Terrain terrain) {
            this.view = view;
            this.highestRoof = terrain.usableHeight() - 1;
            this.variation = variation;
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
            for (TemplateView.HighestColumn column : view.highestLayer()) {
                touches[index(column.x, column.z)] = true;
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
            if (touches[index(x, z)] && !column.rock(roof(column, x, z, anchorY))) {
                return "has no natural rock within " + variation + " blocks above y " + (above + 1) + " to hang from";
            }
            if (!column.open(lowestFree(anchorY) - 1, above)) {
                return free == 0 ? "is not free where the structure hangs" : "is not free from the ceiling to " + free + " blocks below the structure";
            }
            return column.looseAbove(above, above) ? "has loose ground above it that falls into the structure" : null;
        }

        /** The lowest solid block above the structure in a column, or the first height past the largest gap. */
        private int roof(OpenSpace.Column column, int x, int z, int anchorY) {
            return column.firstSolid(anchorY + top[index(x, z)] + 1, Math.min(anchorY + top[index(x, z)] + variation + 1, highestRoof));
        }

        /** Fills every gap in the columns of the box, with the blocks a foundation would take there. */
        SiteWork fill(OpenSpace land, Rotation rotation, int anchorX, int anchorY, int anchorZ, Box columns) {
            SiteWork work = new SiteWork();
            for (TemplateView.HighestColumn c : view.highestLayer()) {
                int x = anchorX + c.x;
                int z = anchorZ + c.z;
                if (x < columns.minX() || x > columns.maxX() || z < columns.minZ() || z > columns.maxZ()) {
                    continue;
                }
                int from = anchorY + top[index(c.x, c.z)] + 1;
                int roof = roof(land.column(x, z), c.x, c.z, anchorY);
                if (roof > from) {
                    work.add(x, z, from, roof - 1, PlacementBuilder.foundationBlock(c.block, Rotations.toMinecraft(rotation)));
                }
            }
            return work;
        }

        /** The most that {@link #fill} can need, whatever the real ceiling is. */
        VolumeSet mostFilled(int anchorX, int anchorY, int anchorZ) {
            List<Box> boxes = new ArrayList<>();
            for (TemplateView.HighestColumn c : view.highestLayer()) {
                int from = anchorY + top[index(c.x, c.z)] + 1;
                int to = Math.min(from + variation, highestRoof) - 1;
                if (to >= from) {
                    boxes.add(Box.between(anchorX + c.x, from, anchorZ + c.z, anchorX + c.x, to, anchorZ + c.z));
                }
            }
            return Foundation.merged(boxes);
        }

        /** The first liquid of a column between the free distance and the ceiling, or {@link OpenSpace#NONE}. */
        int liquid(OpenSpace.Column column, int x, int z, int anchorY) {
            return column.liquid(lowestFree(anchorY), roof(column, x, z, anchorY) - 1);
        }

        private int lowestFree(int anchorY) {
            return anchorY + lowest - free;
        }
    }

    private static OpenSpace space(Terrain terrain, Shape shape, int lowestAnchor, int highestAnchor) {
        return new OpenSpace(terrain::cell, false, shape.lowestFree(lowestAnchor) - 1, highestAnchor + shape.highest + shape.variation + MARGIN, terrain.usableHeight() - 1);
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
        Shape shape = new Shape(spot.view, spec.ceilingFreeDistance(), spot.type.maxGroundVariation(), terrain);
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
            String here = liquid(land, spot, y, wet);
            if (here != null) {
                liquid = liquid == null ? here : liquid;
                continue;
            }
            if (!entrancesOpen(terrain, spot, y)) {
                search.drop(y, "an entrance route of the structure is blocked");
                continue;
            }
            // The next heights fit too while no column touches the ceiling; it hangs as high as it can.
            while (search.leftFrom(y + 1) == y + 1 && liquid(land, spot, y + 1, wet) == null && entrancesOpen(terrain, spot, y + 1)) {
                y++;
            }
            return FoundSpot.at(y, shape.fill(land, spot.rotation, spot.anchorX, y, spot.anchorZ, spot.extent),
                    shape.mostFilled(spot.anchorX, y, spot.anchorZ));
        }
        return liquid != null ? FoundSpot.refused(RejectionReason.LIQUID, liquid) : FoundSpot.refused(RejectionReason.TERRAIN, search.whyNotAtStart());
    }

    /** Names a liquid in or beside the structure at an anchor height, or null. */
    @Nullable
    private static String liquid(OpenSpace land, Spot spot, int anchorY, Map<Integer, String> wet) {
        String here = wet.get(anchorY);
        if (here != null) {
            return here;
        }
        String beside = land.liquidIn(spot.view.structureSpace().offset(spot.anchorX, anchorY, spot.anchorZ).boxes(), MARGIN, MARGIN, spot.columns);
        return beside == null ? null : "y " + anchorY + ": " + beside;
    }

    private static boolean entrancesOpen(Terrain terrain, Spot spot, int anchorY) {
        return SurfaceMode.ownEntrancesOpen(terrain, spot.template, spot.view, spot.rotation, spot.anchorX, anchorY, spot.anchorZ);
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

    /** The free distance below too: a fortress the game builds later would fill it. */
    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        Box e = spot.extent;
        return PlacementLedger.vanillaSpace(candidate).union(VolumeSet.of(
                Box.between(e.minX(), anchorY - spot.type.spec().ceilingFreeDistance(), e.minZ(), e.maxX(), anchorY - 1, e.maxZ())));
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot found) {
        StructureTypeSpec spec = type.spec();
        return candidate.ceiling(new AirSettings(spec.ceilingMinY(), spec.ceilingMaxY(), spec.ceilingFreeDistance()))
                .withPlanSettings(type.maxGroundVariation(), 0, false, false);
    }

    /**
     * Each column by itself, at the height the placement got. The free distance was asked for when
     * the spot was chosen; what came below since then is no reason to leave the structure half built.
     */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        TemplateView view = template.view(p.libraryRotation());
        Shape shape = new Shape(view, 0, p.planGroundVariation(), terrain);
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
        if (liquid != null) {
            return PartBuilder.Check.fail("ground changed", liquid + " is in or beside the structure");
        }
        return PartBuilder.Check.work(shape.fill(land, p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ(), columns));
    }
}
