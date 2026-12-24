package com.mahghuuuls.structureabstractions.generation;

import java.util.function.IntBinaryOperator;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * On a coast: the front of the template stands in the sea and its back on land, with its ground layer
 * level with the surface of the sea. A foundation fills below it everywhere but in the front third.
 */
final class CoastMode extends FrontMode {

    static final CoastMode INSTANCE = new CoastMode();

    /** How many of 100 columns of the front third must be sea, and of the back third land. */
    private static final int SHARE = 70;
    private static final String LAND = "back third are land";
    /** The kind of biome that tells the sea from a river or a lake. */
    private static final String SEA = "OCEAN";

    private CoastMode() {
    }

    /** The front stands in the sea, so only the back is asked. */
    @Override
    Box biomeColumns(Spot turned) {
        return turned.view.backThird().offset(turned.anchorX, 0, turned.anchorZ);
    }

    /**
     * The shares of sea and land by the surface alone, with room for its error, refuse most turns; then the
     * real ground of every column, the foundation and the entrances.
     */
    @Override
    FoundSpot fitTurned(Terrain terrain, Spot spot) {
        int sea = terrain.seaSurface();
        int anchorY = sea - spot.template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + spot.template.sizeY() > terrain.buildHeight()) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "with its ground layer at the surface of the sea, y " + sea
                    + ", the template does not fit between the floor and the top of the world");
        }
        Box front = spot.view.frontThird().offset(spot.anchorX, 0, spot.anchorZ);
        Box back = spot.view.backThird().offset(spot.anchorX, 0, spot.anchorZ);
        if (!atSea(terrain, front)) {
            return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + "no column of its front third lies in a biome of the kind " + SEA);
        }
        int highest = sea + spot.type.maxGroundVariation();
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain.surfaceReadable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        int depth = spot.type.spec().waterDepthSet() ? spot.type.spec().minWaterDepth() : StructureTypeSpec.DEFAULT_COAST_DEPTH;
        // The floor of the sea can be one block higher or lower than the surface alone tells.
        String wrong = tooFew(front, (x, z) -> terrain.waterDepth(x, z) >= depth - 1, "front third are sea at least " + (depth - 1) + " deep");
        if (wrong == null) {
            wrong = tooFew(back, (x, z) -> terrain.waterDepth(x, z) <= 1, LAND + " or water one block deep");
        }
        if (wrong != null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + wrong);
        }
        int[] top = highestColumn(terrain, spot.columns);
        if (terrain.highestSurface(top[0], top[1]) > highest) {
            FoundSpot unreadable = unreadable(terrain, top[0] >> 4, top[1] >> 4);
            wrong = unreadable != null ? null : wrongLand(terrain, Box.between(top[0], 0, top[1], top[0], 0, top[1]), highest);
            if (unreadable != null || wrong != null) {
                return unreadable != null ? unreadable : FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + wrong);
            }
        }
        // Lakes, caves and ravines, lava under them and the entrances need the whole land.
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        wrong = tooFew(front, (x, z) -> terrain.waterDepthInFull(x, z) >= depth, "front third are sea at least " + depth + " deep");
        if (wrong == null) {
            // Ice on the sea is no land.
            wrong = tooFew(back, (x, z) -> terrain.groundHeight(x, z, false) >= 0 && terrain.waterDepthInFull(x, z) == 0, LAND);
        }
        if (wrong == null) {
            wrong = wrongLand(terrain, spot.columns, highest);
        }
        if (wrong != null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + wrong);
        }
        Foundation foundation = SurfaceMode.foundation(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.type.foundationDepth(),
                standing(spot.view, spot.anchorX, spot.anchorZ), 0);
        if (foundation == null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + "a floor column behind its front third has no ground within the foundation depth of "
                    + spot.type.foundationDepth(), -1);
        }
        return SurfaceMode.ownEntrancesOpen(terrain, spot.template, spot.view, spot.rotation, spot.anchorX, anchorY, spot.anchorZ) ? FoundSpot.at(anchorY, foundation)
                : FoundSpot.refused(RejectionReason.TERRAIN, turn(spot) + "an entrance of its own would be blocked", foundation.deepest());
    }

    /** What is wrong when too few of the columns are as they must be, or null. */
    @Nullable
    private static String tooFew(Box columns, SurfaceMode.Columns good, String what) {
        int found = 0;
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                found += good.includes(x, z) ? 1 : 0;
            }
        }
        int all = columns.sizeX() * columns.sizeZ();
        return found * 100 >= all * SHARE ? null : found + " of " + all + " columns of its " + what + "; it needs " + SHARE + " of 100";
    }

    private static String tooHigh(int x, int z, int height, int highest) {
        return "the ground at " + x + " " + z + " is at y " + height + ", above y " + highest;
    }

    /** Whether one of the columns lies in a biome of the sea, which a river or a lake does not. */
    private static boolean atSea(Terrain terrain, Box columns) {
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                if (terrain.biomeTypes(x, z).contains(SEA)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** What holds for each column alone: no lava, and no ground above the height. The first column where it does not, or null. */
    @Nullable
    private static String wrongLand(Terrain terrain, Box columns, int highest) {
        return wrongLand((x, z) -> terrain.groundHeight(x, z, true), columns, highest, (x, z) -> false);
    }

    @Nullable
    private static String wrongLand(IntBinaryOperator land, Box columns, int highest, SurfaceMode.Columns standing) {
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int ground = land.applyAsInt(x, z);
                if (ground == Terrain.LIQUID) {
                    return "the column at " + x + " " + z + " is topped by lava";
                }
                if (ground == Terrain.NONE && standing.includes(x, z)) {
                    return "there is no ground under the boulder at " + x + " " + z;
                }
                if (ground > highest) {
                    return tooHigh(x, z, ground, highest);
                }
            }
        }
        return null;
    }

    /** The columns that get a foundation: all but the front third, where piles are the author's. */
    private static SurfaceMode.Columns standing(TemplateView view, int anchorX, int anchorZ) {
        Box front = view.frontThird().offset(anchorX, 0, anchorZ);
        return (x, z) -> x < front.minX() || x > front.maxX() || z < front.minZ() || z > front.maxZ();
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return candidate.withPlanSettings(type.maxGroundVariation(), type.foundationDepth(), false, true).coast();
    }

    /** What holds for each column alone; the shares were counted for the whole and are not asked again. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        TemplateView view = template.view(p.libraryRotation());
        int floor = p.anchorY() + template.declarations().groundLevel();
        int highest = floor + p.planGroundVariation();
        Boulders boulders = new Boulders(terrain, p, view);
        SurfaceMode.Columns standing = standing(view, p.anchorX(), p.anchorZ());
        // The search under a boulder goes the depth of a trunk below the height it is given, and here it must end where the foundation does.
        int lowest = floor - 1 - p.planFoundationDepth() + SurfaceMode.TRUNK;
        String wrong = wrongLand((x, z) -> boulders.under(x, z, terrain.groundHeight(x, z, true), lowest, highest, true), columns, highest,
                standing);
        return wrong != null ? PartBuilder.Check.fail("ground changed", wrong)
                : SurfaceMode.foundationCheck(terrain, p, template, area, standing, SurfaceMode.TRUNK);
    }
}
