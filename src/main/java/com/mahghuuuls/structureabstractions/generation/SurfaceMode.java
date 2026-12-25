package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * On the ground surface: every column has ground that is even enough and not under a liquid the
 * type refuses, the template's ground layer sits on that ground, and a foundation fills the gaps
 * below it. With hillside excavation off the ground layer sits on the highest ground of the
 * columns, so no ground above the floor is dug out; with it on it sits on the lowest, and the
 * template's clear spaces may remove up to the allowed ground variation above the floor.
 */
final class SurfaceMode extends SiteMode {

    static final SurfaceMode INSTANCE = new SurfaceMode();

    private SurfaceMode() {
    }

    @Override
    int around(StructureTypeSpec spec) {
        return 0;
    }

    @Override
    int around(Placement placement) {
        return 0;
    }

    @Override
    int heights(StructureTypeSpec spec, Template template) {
        return 0;
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return 0;
    }

    /** Ground, height, foundation, then the template's own entrances. */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        Box columns = spot.columns;
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int[] chunk : cornersFirst(columns)) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            for (int x = Math.max(columns.minX(), chunk[0] << 4); x <= Math.min(columns.maxX(), (chunk[0] << 4) + 15); x++) {
                for (int z = Math.max(columns.minZ(), chunk[1] << 4); z <= Math.min(columns.maxZ(), (chunk[1] << 4) + 15); z++) {
                    int g = terrain.groundHeight(x, z, spec.allowWater());
                    if (g == Terrain.LIQUID) {
                        return FoundSpot.refused(RejectionReason.LIQUID, null);
                    }
                    lowest = Math.min(lowest, g);
                    highest = Math.max(highest, g);
                    if (spot.ahead && !SiteRules.evenEnough(lowest, highest, spot.type.maxGroundVariation())) {
                        return FoundSpot.refused(RejectionReason.TERRAIN, null);
                    }
                }
            }
        }
        if (!SiteRules.evenEnough(lowest, highest, spot.type.maxGroundVariation())) {
            return FoundSpot.refused(RejectionReason.TERRAIN, null);
        }
        int anchorY = anchorY(spec.hillsideExcavation(), lowest, highest, spot.template.declarations().groundLevel());
        if (anchorY < 1 || anchorY + spot.template.sizeY() > terrain.buildHeight()) {
            return FoundSpot.refused(RejectionReason.TERRAIN, null);
        }
        Foundation foundation = foundation(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.type.foundationDepth());
        if (foundation == null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, -1);
        }
        String thin = thinLand(terrain, spot, anchorY);
        if (thin != null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, thin);
        }
        return ownEntrancesOpen(terrain, spot.template, spot.view, spot.rotation, spot.anchorX, anchorY, spot.anchorZ) ? FoundSpot.at(anchorY, foundation)
                : FoundSpot.refused(RejectionReason.TERRAIN, foundation.deepest());
    }

    /** The solid natural blocks that must hold a floor column where the land floats. */
    static final int THICKNESS = 4;

    /**
     * Where nothing lies at the bottom of the world below a floor column, its land floats: why it is too
     * thin to carry the structure there, or null. In a dimension with a bottom this changes nothing.
     */
    @Nullable
    static String thinLand(Terrain terrain, Spot spot, int anchorY) {
        for (FloorColumn c : spot.view.floorColumns()) {
            int x = spot.anchorX + c.x();
            int z = spot.anchorZ + c.z();
            if (terrain.cell(x, 0, z) != OpenSpace.Cell.OPEN) {
                continue;
            }
            int ground = terrain.groundBelow(x, anchorY + c.bottomY() - 1, z, spot.type.foundationDepth());
            for (int y = ground; y > ground - THICKNESS; y--) {
                OpenSpace.Cell cell = terrain.cell(x, y, z);
                if (cell != OpenSpace.Cell.ROCK && cell != OpenSpace.Cell.LOOSE) {
                    return "the floating land at " + x + " " + z + " is less than " + THICKNESS + " blocks thick";
                }
            }
        }
        return null;
    }

    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return piece.counted;
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return piece.counted.minY() <= 0 && piece.counted.maxY() >= top;
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return piece.toString();
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return PlacementLedger.vanillaSpace(candidate);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return type.builtInParts() ? candidate.inParts().withPlanSettings(type.maxGroundVariation(), type.foundationDepth(),
                type.spec().hillsideExcavation(), type.spec().allowWater()) : candidate;
    }

    /**
     * Every column's ground is no liquid and within the ground variation from the planned floor,
     * and each floor column has ground within the foundation depth, but for a few columns that
     * lost their ground after the plan was made, see {@link LostGround}.
     */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        int[] band = groundBand(p.planHillsideExcavation(), p.anchorY() + template.declarations().groundLevel(),
                p.planGroundVariation());
        int low = band[0];
        int high = band[1];
        Boulders boulders = new Boulders(terrain, p, template.view(p.libraryRotation()));
        LostGround lost = new LostGround(p.foundation());
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int g = boulders.under(x, z, terrain.groundHeight(x, z, p.planAllowWater()), low, high, p.planAllowWater());
                if (g == Terrain.LIQUID) {
                    return PartBuilder.Check.fail("ground changed", "the column at " + x + " " + z + " is topped by a liquid");
                }
                g = groundUnderTree(terrain, x, z, g, low);
                if (g > high) {
                    return PartBuilder.Check.fail("ground changed", "the ground at " + x + " " + z + " is at y " + g + ", above y " + high + ", the highest planned for it");
                }
                if (g < low) {
                    lost.add(x, z);
                }
            }
        }
        return foundationCheck(terrain, p, template, area, lost);
    }

    /**
     * How deep a tree may have put its trunk into the ground, in blocks. Some mods set the lowest
     * logs of a tree in place of the grass and the soil below it, after the plan was made.
     */
    static final int TRUNK = 3;

    /**
     * The ground of a column as the plan could know it: {@code ground}, or {@code lowest} when the
     * ground is less than that only because a trunk replaced its top blocks. A real hole, or a trunk
     * that reaches deeper than {@link #TRUNK}, changes nothing.
     */
    static int groundUnderTree(Terrain terrain, int x, int z, int ground, int lowest) {
        return ground >= 0 && ground < lowest && lowest - ground <= TRUNK && trunk(terrain, x, z, ground + 1, lowest) ? lowest : ground;
    }

    /** Whether every block of the column between the heights, both included, is tree wood. */
    private static boolean trunk(Terrain terrain, int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) {
            if (!BlockKinds.treeWood(terrain.block(x, y, z))) {
                return false;
            }
        }
        return true;
    }

    /** The foundation a part needs on the land as it is, or why it cannot get one. */
    static PartBuilder.Check foundationCheck(Terrain terrain, Placement p, Template template, Box area, LostGround lost) {
        return foundationCheck(terrain, p, template, area, (x, z) -> true, lost);
    }

    /**
     * As {@link #foundationCheck(Terrain, Placement, Template, Box, LostGround)}, for a structure that stands on the ground only in some columns.
     *
     * @param lost the columns the mode found without their planned ground, joined by the floor columns that have none here; null on a
     *             floor under a roof, where none may lack it and no trunk may lie below the foundation depth ({@link #TRUNK})
     */
    static PartBuilder.Check foundationCheck(Terrain terrain, Placement p, Template template, Box area, Columns standing,
                                             @Nullable LostGround lost) {
        Foundation foundation = foundation(terrain, template.view(p.libraryRotation()), p.anchorX(), p.anchorY(), p.anchorZ(), p.planFoundationDepth(),
                (x, z) -> x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ() && standing.includes(x, z), lost == null ? 0 : TRUNK, lost);
        if (foundation == null) {
            return PartBuilder.Check.fail("ground changed", "a floor column has no ground within the foundation depth of " + p.planFoundationDepth());
        }
        if (lost != null && lost.tooMuch()) {
            return PartBuilder.Check.fail("ground changed", lost + "; at most " + LostGround.MOST + " of a part may");
        }
        List<Box> extra = new ArrayList<>();
        for (Foundation.Fill fill : foundation.fills()) {
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                if (!p.foundation().contains(fill.box.minX(), y, fill.box.minZ())) {
                    extra.add(Box.between(fill.box.minX(), y, fill.box.minZ(), fill.box.minX(), y, fill.box.minZ()));
                }
            }
        }
        return new PartBuilder.Check(null, "", foundation, VolumeSet.of(extra));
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
        TemplateTransform t = template.transform(rotation, anchorX, anchorY, anchorZ);
        for (Box route : routes) {
            Set<Long> written = new HashSet<>();
            for (TemplateBlock b : template.blocks().in(t.toTemplate(route))) {
                if (!b.air()) {
                    written.add(posKey(t.worldX(b.x(), b.z()), t.worldY(b.y()), t.worldZ(b.x(), b.z())));
                }
            }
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
        return foundation(terrain, view, anchorX, anchorY, anchorZ, depth, (x, z) -> true, 0, null);
    }

    /** Which world columns a foundation is worked out for. */
    interface Columns {
        boolean includes(int x, int z);
    }

    /**
     * {@link #foundation(Terrain, TemplateView, int, int, int, int)} for the floor columns the filter includes only.
     *
     * @param trunk   how many blocks below {@code depth} the ground may lie where a tree's trunk fills all of them
     * @param lost    the columns that get the foundation of the plan again; one without ground is added to them. Null when none may lack it
     */
    @Nullable
    static Foundation foundation(Terrain terrain, TemplateView view, int anchorX, int anchorY, int anchorZ, int depth, Columns columns,
                                 int trunk, @Nullable LostGround lost) {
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
            if (g == Terrain.NONE && trunk > 0) {
                int under = terrain.groundBelow(x, top - depth - 1, z, trunk - 1);
                g = under != Terrain.NONE && trunk(terrain, x, z, under + 1, top - depth) ? under : Terrain.NONE;
            }
            // A block inside a clear space is removed when the placement is built, so it holds nothing up.
            while (g != Terrain.NONE && clear.contains(x, g, z)) {
                int rest = depth - (top - g) - 1;
                g = rest < 0 ? Terrain.NONE : terrain.groundBelow(x, g - 1, z, rest);
            }
            if (g == Terrain.NONE) {
                if (lost == null) {
                    return null;
                }
                lost.add(x, z);
            }
            if (lost != null && lost.contains(x, z)) {
                g = lost.plannedGround(x, top, z, depth + trunk);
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
}
