package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * On a floor below rock, found by height and not by the height map: the ground of a dimension with
 * a roof, and the floor of a cave. Every column has natural ground within the ground variation of
 * the floor, and no liquid lies in the structure, its foundation or beside them. Ground asks for
 * open space above every column. A cave floor asks for it above half of them, with nothing but
 * natural rock in the others, and for rock above every column, so it never stands in the open.
 */
final class FloorMode extends SiteMode {

    /** Ground-surface types where the land has a roof. */
    static final FloorMode GROUND = new FloorMode(false);
    static final FloorMode CAVE = new FloorMode(true);

    /** The distance a liquid keeps from the structure and its foundation. */
    private static final int MARGIN = 1;

    private final boolean cave;

    private FloorMode(boolean cave) {
        this.cave = cave;
    }

    @Override
    int around(StructureTypeSpec spec) {
        return MARGIN;
    }

    @Override
    int around(Placement placement) {
        return MARGIN;
    }

    private int minY(StructureTypeSpec spec) {
        return cave ? spec.caveFloorMinY() : spec.groundMinY();
    }

    private int maxY(StructureTypeSpec spec) {
        return cave ? spec.caveFloorMaxY() : spec.groundMaxY();
    }

    /** Every height the floor may have; those that do not fit the template or the dimension are left out later. */
    @Override
    int heights(StructureTypeSpec spec, Template template) {
        return maxY(spec) - minY(spec) + 1;
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return lowestFloor(spec, template) - template.declarations().groundLevel();
    }

    /** The lowest floor that keeps the template above the lowest layer of the world. */
    private int lowestFloor(StructureTypeSpec spec, Template template) {
        return Math.max(minY(spec), template.declarations().groundLevel() + 1);
    }

    /** What a column must be around a floor: its ground lies in the band, and above it the space is free, or natural rock in a cave. */
    private static final class Rule {
        /** The highest and lowest ground of a column, from the floor. */
        final int up;
        final int down;
        /** The lowest and the highest layer of the structure space, from the floor. */
        final int bottom;
        final int top;

        Rule(boolean hillside, int variation, Template template, TemplateView view) {
            up = hillside ? variation : 0;
            down = hillside ? 0 : variation;
            bottom = view.structureSpace().bounds().minY() - template.declarations().groundLevel();
            // At least 1 free block, so a structure of a single layer is not set into solid rock.
            top = Math.max(up + 1, view.structureSpace().bounds().maxY() - template.declarations().groundLevel());
        }
    }

    /** What is wrong with a column at a floor height, or null; a liquid is asked separately. */
    @Nullable
    private String wrong(OpenSpace.Column column, int floor, Rule rule) {
        int ground = column.floor(floor + rule.up, floor - rule.down);
        if (ground == OpenSpace.NONE) {
            return "has no floor of natural ground";
        }
        // A cellar of a cave structure is dug into rock, so what lies below the ground is asked too.
        if (cave ? !column.openOrNatural(Math.min(ground, floor + rule.bottom - 1), floor + rule.top) : !column.open(ground, floor + rule.top)) {
            return cave ? "holds a block that is no natural rock" : "is not free up to the top of the structure";
        }
        if (cave && !column.below(floor + rule.top)) {
            return "has no rock above it";
        }
        return column.looseAbove(ground, floor + rule.top) ? "has loose ground above it that falls into the structure" : null;
    }

    private OpenSpace space(Terrain terrain, boolean waterAllowed, int lowest, int highest) {
        return new OpenSpace(terrain::cell, waterAllowed && !cave, lowest, highest, terrain.usableHeight() - 1);
    }

    /**
     * Every floor height is tried from the seeded start upward and then from the lowest. All
     * columns are asked first, for all heights that are left, so a spot without a floor costs a few
     * columns only. Then each height that is left is asked for liquids, foundation and entrances.
     */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        Template template = spot.template;
        int groundLevel = template.declarations().groundLevel();
        int lowest = lowestFloor(spec, template);
        int highest = Math.min(maxY(spec), terrain.usableHeight() - template.sizeY() + groundLevel);
        if (highest < lowest) {
            return FoundSpot.refused(RejectionReason.INVALID, "between floor y " + minY(spec) + " and " + maxY(spec)
                    + " the structure does not fit into this dimension, which ends at y " + terrain.usableHeight());
        }
        Rule rule = new Rule(!cave && spec.hillsideExcavation(), spot.type.maxGroundVariation(), template, spot.view);
        int depth = spot.type.foundationDepth();
        OpenSpace land = space(terrain, spec.allowWater(), lowest - groundLevel - depth - MARGIN - 1, highest + rule.top + MARGIN);
        Search search = new Search(lowest, highest, spot.heightStart, rule, spot.extent);
        for (int[] chunk : cornersFirst(spot.extent)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            for (int x = Math.max(spot.extent.minX(), chunk[0] << 4); x <= Math.min(spot.extent.maxX(), (chunk[0] << 4) + 15); x++) {
                for (int z = Math.max(spot.extent.minZ(), chunk[1] << 4); z <= Math.min(spot.extent.maxZ(), (chunk[1] << 4) + 15); z++) {
                    if (!search.take(x, z, land.column(x, z))) {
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
        String wet = null;
        Integer noFoundation = null;
        for (int floor = search.first(); floor != OpenSpace.NONE; floor = search.after(floor)) {
            int anchorY = floor - groundLevel;
            if (!search.touched.contains(floor)) {
                search.drop(floor, "no free column has its ground at the floor");
                continue;
            }
            if (search.wet.containsKey(floor)) {
                wet = wet == null ? search.wet.get(floor) : wet;
                continue;
            }
            Foundation foundation = SurfaceMode.foundation(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, depth);
            if (foundation == null) {
                noFoundation = -1;
                search.drop(floor, "a floor column has no ground within the foundation depth of " + depth);
                continue;
            }
            String liquid = liquidBeside(land, spot.view.structureSpace().offset(spot.anchorX, anchorY, spot.anchorZ), boxes(foundation), spot.columns);
            if (liquid != null) {
                wet = wet == null ? "y " + floor + ": " + liquid : wet;
                continue;
            }
            if (!SurfaceMode.ownEntrancesOpen(terrain, template, spot.view, spot.rotation, spot.anchorX, anchorY, spot.anchorZ)) {
                search.drop(floor, "an entrance route of the structure is blocked");
                continue;
            }
            return FoundSpot.at(anchorY, foundation);
        }
        if (wet != null) {
            return FoundSpot.refused(RejectionReason.LIQUID, wet);
        }
        return FoundSpot.refused(RejectionReason.TERRAIN, search.whyNotAtStart(), noFoundation);
    }

    /** The floor heights of a spot that every column taken so far allows. */
    private final class Search extends HeightSearch {
        private final Rule rule;
        private final int all;
        /** Heights at which some free column has its ground at the floor itself, so the structure stands on it. */
        final Set<Integer> touched = new HashSet<>();
        /** How many columns are not free, by height. */
        private final Map<Integer, Integer> blocked = new HashMap<>();
        /** The first liquid found in a column, by height. */
        final Map<Integer, String> wet = new HashMap<>();

        Search(int lowest, int highest, int start, Rule rule, Box extent) {
            super(lowest, highest, start);
            this.rule = rule;
            this.all = extent.sizeX() * extent.sizeZ();
        }

        /** Asks one more column; false when no height is left. */
        boolean take(int x, int z, OpenSpace.Column column) {
            for (int floor = lowestLeft(); floor != NONE; floor = leftFrom(floor + 1)) {
                String wrong = wrong(column, floor, rule);
                if (wrong != null) {
                    drop(floor, "the column at " + x + " " + z + " " + wrong);
                    continue;
                }
                int ground = column.floor(floor + rule.up, floor - rule.down);
                int liquid = column.liquid(ground + 1, floor + rule.top);
                if (liquid != OpenSpace.NONE) {
                    wet.putIfAbsent(floor, "y " + floor + ": a liquid at " + x + " " + liquid + " " + z);
                }
                if (column.open(ground, floor + rule.top)) {
                    if (ground == floor) {
                        touched.add(floor);
                    }
                } else if (blocked.merge(floor, 1, Integer::sum) > all / 2) {
                    drop(floor, "less than half of the columns are free");
                }
            }
            return lowestLeft() != NONE;
        }
    }

    /** The first liquid in the structure space, the foundation or within {@link #MARGIN} beside or below them, inside the columns; in a cave above them too. */
    @Nullable
    private String liquidBeside(OpenSpace land, VolumeSet space, List<Box> foundation, Box within) {
        List<Box> boxes = new ArrayList<>(space.boxes());
        boxes.addAll(foundation);
        return land.liquidIn(boxes, MARGIN, cave ? MARGIN : 0, within);
    }

    private static List<Box> boxes(Foundation foundation) {
        List<Box> boxes = new ArrayList<>();
        for (Foundation.Fill fill : foundation.fills()) {
            boxes.add(fill.box);
        }
        return boxes;
    }

    /** A cave floor meets a vanilla piece as an underground structure does, ground as ground does. */
    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return cave ? piece.below : piece.counted;
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return cave ? UndergroundMode.INSTANCE.countsUpward(piece, top) : SurfaceMode.INSTANCE.countsUpward(piece, top);
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return cave ? piece.belowText() : piece.toString();
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return PlacementLedger.vanillaSpace(candidate);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return cave ? candidate.caveFloor().withPlanSettings(type.maxGroundVariation(), type.foundationDepth(), false, false)
                : SurfaceMode.INSTANCE.withSettings(candidate, type, fit);
    }

    /**
     * Each column by itself, around the height the placement got: its floor, what lies above it,
     * liquids and the foundation. How many columns of a cave floor are free was asked for the
     * whole spot; one part can hold all those that are not. A liquid is looked for beside the
     * foundation of the neighbouring parts too, as it was recorded.
     */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        TemplateView view = template.view(p.libraryRotation());
        int floor = p.anchorY() + template.declarations().groundLevel();
        Rule rule = new Rule(p.planHillsideExcavation(), p.planGroundVariation(), template, view);
        OpenSpace land = space(terrain, p.planAllowWater(), p.anchorY() - p.planFoundationDepth() - MARGIN - 1, floor + rule.top + MARGIN);
        Box own = view.extent().offset(p.anchorX(), 0, p.anchorZ()).withinColumns(columns);
        if (own != null) {
            for (int x = own.minX(); x <= own.maxX(); x++) {
                for (int z = own.minZ(); z <= own.maxZ(); z++) {
                    String wrong = wrong(land.column(x, z), floor, rule);
                    if (wrong != null) {
                        return PartBuilder.Check.fail("ground changed", "the column at " + x + " " + z + " " + wrong + " at floor y " + floor);
                    }
                }
            }
        }
        PartBuilder.Check foundation = SurfaceMode.foundationCheck(terrain, p, template, area, (x, z) -> true, null);
        if (foundation.reason != null) {
            return foundation;
        }
        List<Box> below = boxes(foundation.foundation);
        below.addAll(p.foundation().boxes());
        String liquid = liquidBeside(land, p.structureSpace(), below, columns);
        return liquid == null ? foundation : PartBuilder.Check.fail("ground changed", liquid + " is in or beside the structure");
    }
}
