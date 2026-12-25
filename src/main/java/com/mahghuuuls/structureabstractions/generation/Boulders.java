package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * Looks for the ground under a boulder that the game or a land mod set on a column after the plan
 * was made. The boulder may stay where nothing of the placement takes its place, any other rise is
 * a rise. A boulder that reaches deeper than the search counts as no ground. For the check of a part only; the plan counts a boulder as ground.
 */
final class Boulders {

    private final Terrain terrain;
    private final VolumeSet routes;
    private final VolumeSet clear;

    Boulders(Terrain terrain, Placement p, TemplateView view) {
        this.terrain = terrain;
        this.routes = VolumeSet.of(p.accessRoutes());
        this.clear = view.clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
    }

    /**
     * The ground of a column as the plan could know it: {@code ground} itself when it is not above
     * the highest planned one or when something else than a boulder and open space lies above that,
     * and otherwise the ground at or below the highest planned one, see {@link #carrying}. A boulder
     * in a cell of an entrance route that the placement does not clear counts as a rise at every
     * height of such a column: it would stay there, and the last step would find the entrance blocked.
     * {@link Terrain#LIQUID} for a liquid between the highest planned ground and the ground found, or on
     * top of what lies deeper; {@link Terrain#NONE} for no ground within the depth of a trunk below the lowest planned one.
     *
     * @param water whether the type may stand in water, which then is no liquid
     */
    int under(int x, int z, int ground, int lowest, int highest, boolean water) {
        if (ground <= highest) {
            return ground;
        }
        int deepest = Math.max(0, lowest - SurfaceMode.TRUNK);
        for (int y = deepest; y <= ground; y++) {
            boolean boulder = boulder(x, y, z);
            if (boulder ? routes.contains(x, y, z) && !clear.contains(x, y, z) : y > highest && !free(terrain.cell(x, y, z), water)) {
                return ground;
            }
        }
        int under = carrying(x, z, highest, deepest);
        for (int y = Math.max(under + 1, deepest); y <= highest; y++) {
            OpenSpace.Cell cell = terrain.cell(x, y, z);
            if (liquid(cell, water)) {
                return Terrain.LIQUID;
            }
        }
        int y = deepest;
        while (under == Terrain.NONE && y > 0 && (terrain.cell(x, y, z) == OpenSpace.Cell.OPEN || boulder(x, y, z))) {
            y--;
        }
        return under == Terrain.NONE && liquid(terrain.cell(x, y, z), water) ? Terrain.LIQUID : under;
    }

    private static boolean liquid(OpenSpace.Cell cell, boolean water) {
        return cell == OpenSpace.Cell.LAVA || cell == OpenSpace.Cell.WATER && !water;
    }

    /**
     * The highest ground between two heights that is land, or a boulder that rests on land without a
     * gap; {@link Terrain#NONE} without one. A boulder over a hole or a liquid carries nothing.
     */
    private int carrying(int x, int z, int highest, int deepest) {
        int from = highest;
        while (from >= deepest) {
            int found = terrain.groundBelow(x, from, z, from - deepest);
            if (found == Terrain.NONE) {
                return found;
            }
            int foot = found;
            while (foot >= deepest && boulder(x, foot, z)) {
                foot--;
            }
            if (foot >= deepest && terrain.groundBelow(x, foot, z, 0) == foot) {
                return found;
            }
            from = foot;
        }
        return Terrain.NONE;
    }

    private boolean boulder(int x, int y, int z) {
        return WayDigging.boulder(terrain.block(x, y, z));
    }

    private static boolean free(OpenSpace.Cell cell, boolean water) {
        return cell == OpenSpace.Cell.OPEN || water && cell == OpenSpace.Cell.WATER;
    }
}
