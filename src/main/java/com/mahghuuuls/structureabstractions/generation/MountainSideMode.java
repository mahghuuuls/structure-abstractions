package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * In the side of a mountain: the front of the template is open and level with the ground before it, its
 * back lies in the rock. Rock is removed in the template's clear spaces only.
 */
final class MountainSideMode extends FrontMode {

    static final MountainSideMode INSTANCE = new MountainSideMode();

    /** The columns at the front that must be open. */
    private static final int FRONT = 3;
    /** How far below the floor the ground of a front column may lie. */
    private static final int DROP = 6;
    /** How many of 100 columns of the back third must be rock, and up to which height above the floor. */
    private static final int SHARE = 60;
    private static final int WALL = 8;

    private MountainSideMode() {
    }

    @Override
    Box biomeColumns(Spot turned) {
        return turned.extent;
    }

    /**
     * The highest front column, then the surface alone with room for its error, refuse most spots by the drop before
     * the gate and the height of the mountain; then the rock, liquids, foundation and entrances by the whole land.
     */
    @Override
    FoundSpot fitTurned(Terrain terrain, Spot spot) {
        Box front = spot.view.frontColumns(FRONT).offset(spot.anchorX, 0, spot.anchorZ);
        Box back = spot.view.backThird().offset(spot.anchorX, 0, spot.anchorZ);
        int space = spot.view.structureSpace().bounds().maxY();
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain.surfaceReadable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        Heights ground = (x, z) -> terrain.groundHeight(x, z, false);
        int[] high = highestColumn(terrain, front);
        FoundSpot unknown = unreadable(terrain, high[0] >> 4, high[1] >> 4);
        if (unknown != null) {
            return unknown;
        }
        // The floor lies at least as high as the ground of this column, and no ground more than one block above its surface.
        int least = ground.at(high[0], high[1]);
        String wrong = tooDeep(Box.between(high[0], 0, high[1], high[0], 0, high[1]), ground, least);
        if (wrong == null) {
            wrong = tooDeep(front, (x, z) -> Math.min(terrain.highestSurface(x, z), least), least, DROP + 1);
        }
        if (wrong == null) {
            int lowestTop = wallTop(spot, least, space);
            wrong = tooLittleRock(back, (x, z) -> terrain.highestSurface(x, z) + 1 >= lowestTop);
        }
        if (wrong != null) {
            return refused(spot, wrong);
        }
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        int floor = highest(front, ground);
        wrong = tooDeep(front, ground, floor);
        if (wrong != null) {
            return refused(spot, wrong);
        }
        int anchorY = floor - spot.template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + spot.template.sizeY() > terrain.buildHeight()) {
            return refused(spot, "with its floor at y " + floor + " the template does not fit between the floor and the top of the world");
        }
        int from = floor;
        int top = wallTop(spot, floor, space);
        wrong = tooLittleRock(back, (x, z) -> rock(terrain, x, z, from, top));
        if (wrong == null) {
            wrong = liquid(terrain, spot.view.structureSpace().offset(spot.anchorX, anchorY, spot.anchorZ), spot.columns);
        }
        if (wrong != null) {
            return refused(spot, wrong);
        }
        Foundation foundation = SurfaceMode.foundation(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.type.foundationDepth());
        if (foundation == null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + "a floor column has no ground within the foundation depth of "
                    + spot.type.foundationDepth(), -1);
        }
        wrong = SurfaceMode.thinLand(terrain, spot, anchorY);
        if (wrong == null && !SurfaceMode.ownEntrancesOpen(terrain, spot.template, spot.view, spot.rotation, spot.anchorX, anchorY, spot.anchorZ)) {
            wrong = "an entrance of its own would be blocked";
        }
        return wrong == null ? FoundSpot.at(anchorY, foundation) : FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + wrong, foundation.deepest());
    }

    private static FoundSpot refused(Spot spot, String wrong) {
        return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + wrong);
    }

    /** A height for each column, or {@link Terrain#LIQUID}. */
    private interface Heights {
        int at(int x, int z);
    }

    private static int highest(Box columns, Heights heights) {
        int highest = Integer.MIN_VALUE;
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                highest = Math.max(highest, heights.at(x, z));
            }
        }
        return highest;
    }

    /**
     * The ground of a front column, without a boulder that was set on it after the plan was made: it
     * may stand before the gate, any other rise may not. A boulder in a cell of an entrance route
     * that the placement does not clear counts as a rise: it would stay there, and the last step
     * would find the entrance blocked.
     */
    private static int underBoulder(Terrain terrain, VolumeSet routes, VolumeSet clear, int x, int z, int floor) {
        int ground = terrain.groundHeight(x, z, false);
        if (ground <= floor) {
            return ground;
        }
        for (int y = floor + 1; y <= ground; y++) {
            boolean boulder = WayDigging.boulder(terrain.block(x, y, z));
            if (boulder ? routes.contains(x, y, z) && !clear.contains(x, y, z) : terrain.cell(x, y, z) != OpenSpace.Cell.OPEN) {
                return ground;
            }
        }
        int under = terrain.groundBelow(x, floor, z, DROP + SurfaceMode.TRUNK);
        for (int y = Math.max(under + 1, floor - DROP - SurfaceMode.TRUNK); y <= floor; y++) {
            OpenSpace.Cell cell = terrain.cell(x, y, z);
            if (cell == OpenSpace.Cell.WATER || cell == OpenSpace.Cell.LAVA) {
                return Terrain.LIQUID;
            }
        }
        return under;
    }

    /** The first front column whose ground does not lie at the floor or a little below it, or null when there is none. */
    @Nullable
    private static String tooDeep(Box front, Heights ground, int floor) {
        return tooDeep(front, ground, floor, DROP);
    }

    @Nullable
    private static String tooDeep(Box front, Heights ground, int floor, int drop) {
        for (int x = front.minX(); x <= front.maxX(); x++) {
            for (int z = front.minZ(); z <= front.maxZ(); z++) {
                int g = ground.at(x, z);
                if (g == Terrain.LIQUID) {
                    return "its front at " + x + " " + z + " is topped by a liquid";
                }
                if (g > floor) {
                    return "its front at " + x + " " + z + " is blocked up to y " + g + ", above its floor at y " + floor;
                }
                if (g < floor - drop) {
                    return "the ground before it at " + x + " " + z + " is " + (g < 0 ? "missing" : "at y " + g) + ", more than " + DROP + " below its floor at y " + floor;
                }
            }
        }
        return null;
    }

    /** The highest y at which the back must be rock: so far above the floor, or the top of the structure space when that is lower. */
    private static int wallTop(Spot spot, int floor, int space) {
        return Math.min(floor + WALL, floor - spot.template.declarations().groundLevel() + space);
    }

    private static boolean rock(Terrain terrain, int x, int z, int from, int to) {
        for (int y = to; y >= from; y--) {
            if (terrain.cell(x, y, z) != OpenSpace.Cell.ROCK) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static String tooLittleRock(Box back, SurfaceMode.Columns rock) {
        int found = 0;
        for (int x = back.minX(); x <= back.maxX(); x++) {
            for (int z = back.minZ(); z <= back.maxZ(); z++) {
                found += rock.includes(x, z) ? 1 : 0;
            }
        }
        int all = back.sizeX() * back.sizeZ();
        return found * 100 >= all * SHARE ? null : found + " of " + all + " columns of its back third are rock; it needs " + SHARE + " of 100";
    }

    /** The first liquid in the space within the columns, or null when there is none. */
    @Nullable
    private static String liquid(Terrain terrain, VolumeSet space, Box columns) {
        for (Box all : space.boxes()) {
            Box box = all.withinColumns(columns);
            if (box == null) {
                continue;
            }
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    for (int y = box.minY(); y <= box.maxY(); y++) {
                        OpenSpace.Cell cell = terrain.cell(x, y, z);
                        if (cell == OpenSpace.Cell.WATER || cell == OpenSpace.Cell.LAVA) {
                            return "a liquid lies in its space at " + x + " " + y + " " + z;
                        }
                    }
                }
            }
        }
        return null;
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return candidate.withPlanSettings(0, type.foundationDepth(), false, false).mountainSide();
    }

    /** The part's own front columns, space and floor; the share of rock was counted for the whole and is not asked again. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        TemplateView view = template.view(p.libraryRotation());
        Box front = view.frontColumns(FRONT).offset(p.anchorX(), 0, p.anchorZ()).withinColumns(columns);
        int floor = p.anchorY() + template.declarations().groundLevel();
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        VolumeSet clear = view.clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        String wrong = front == null ? null
                : tooDeep(front, (x, z) -> SurfaceMode.groundUnderTree(terrain, x, z, underBoulder(terrain, routes, clear, x, z, floor), floor - DROP), floor);
        if (wrong == null) {
            wrong = liquid(terrain, p.structureSpace(), columns);
        }
        return wrong != null ? PartBuilder.Check.fail("ground changed", wrong) : SurfaceMode.foundationCheck(terrain, p, template, area);
    }
}
