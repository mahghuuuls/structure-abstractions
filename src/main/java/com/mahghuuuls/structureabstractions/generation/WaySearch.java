package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Door;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.WayIn;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/**
 * Finds the way into an underground structure at a height: from one of the template's doors for a
 * way in straight out into the rock, level or with one block up or down for each block forward,
 * until it comes out in a cave or on the surface, whichever the type allows. The shortest way wins, then
 * the one to a cave, then the door that is declared first.
 * <p>
 * The land in front of a door is read once and used for every height that is asked. A search goes
 * forward step by step and keeps every floor height it can have reached there, so no course is
 * missed and none is followed alone.
 */
final class WaySearch {

    /** An open space smaller than this many blocks of air is no cave. */
    static final int CAVE_AIR = 64;
    /** An end of a way with a liquid this near is not used: the liquid could run into the structure. */
    static final int DRY = 8;
    /** A step may have its ground this many blocks deeper than its floor; the library puts a block there. */
    private static final int DEEPEST_GAP = 3;
    /** How far above and below the dug cells of a step the way keeps its space: its floor or roof block, and one more. */
    private static final int KEPT_UP_AND_DOWN = 2;

    /** The spaces of others that no way may touch, whatever they are. */
    interface Taken {
        List<Box> near(Box area);
    }

    /** A way that was found. */
    static final class Way {
        final WayIn record;
        /** The cells to dig, one box for each step from the door on. */
        final List<Box> dug;

        Way(WayIn record, List<Box> dug) {
            this.record = record;
            this.dug = dug;
        }

        /** Everything the way changes, with one block around it. */
        VolumeSet reserved() {
            List<Box> boxes = new ArrayList<>();
            Box run = null;
            for (Box step : dug) {
                Box kept = kept(step, record.direction(), record.lining() != null);
                // Steps of one height make one box.
                if (run != null && run.minY() == kept.minY() && run.maxY() == kept.maxY()) {
                    run = run.union(kept);
                } else {
                    if (run != null) {
                        boxes.add(run);
                    }
                    run = kept;
                }
            }
            boxes.add(run);
            return VolumeSet.of(boxes);
        }
    }

    private final Terrain terrain;
    private final StructureTypeSpec spec;
    private final int anchorY0;
    private final int anchorY1;
    /** The longest way to the surface; 0 when the type allows none or the dimension has a roof. */
    private final int longestToSurface;
    private final List<Lane> lanes = new ArrayList<>();
    /** The chunks whose blocks may be read: those of the lanes; a cave is only followed in these. */
    private final Set<Long> known = new HashSet<>();
    @Nullable
    private FoundSpot unreadable;

    /**
     * @param lowest  the lowest anchor height that is asked for
     * @param highest the highest one
     */
    WaySearch(Terrain terrain, SiteMode.Spot spot, Taken taken, int lowest, int highest) {
        this.terrain = terrain;
        this.spec = spot.type.spec();
        this.longestToSurface = terrain.roofed() ? 0 : spec.longestSurfacePath();
        this.anchorY0 = lowest;
        this.anchorY1 = highest;
        Box whole = spot.view.whole();
        for (Door door : spot.view.doors()) {
            if (door.kind().equals(Door.WAY_IN)) {
                lanes.add(new Lane(door, whole, spot.anchorX, spot.anchorZ, taken));
            }
        }
    }

    /**
     * Reads every chunk under the lanes, once a height needs a way: which caves are followed and which
     * vanilla structures are known must not depend on the course that is looked at first.
     */
    private boolean readable() {
        if (known.isEmpty()) {
            for (Lane lane : lanes) {
                for (int[] chunk : SiteMode.cornersFirst(lane.columns())) {
                    if (known.add(ChunkPos.asLong(chunk[0], chunk[1]))) {
                        unreadable = SiteMode.unreadable(terrain, chunk[0], chunk[1]);
                        if (unreadable != null) {
                            return false;
                        }
                    }
                }
            }
        }
        return unreadable == null;
    }

    /** Whether the type allows a way in. */
    static boolean wanted(StructureTypeSpec spec) {
        return longest(spec) > 0;
    }

    /** The longest way in the type allows, of any kind; 0 when it allows none. */
    static int longest(StructureTypeSpec spec) {
        return Math.max(spec.longestCavePath(), spec.longestSurfacePath());
    }

    /** The columns that the ways out of the doors of a turned template can read, relative to its anchor; empty for a type without ways. */
    static List<Box> columns(StructureTypeSpec spec, TemplateView view) {
        List<Box> all = new ArrayList<>();
        if (!wanted(spec)) {
            return all;
        }
        int beside = beside(spec.wayLining() != null);
        for (Door door : view.doors()) {
            if (door.kind().equals(Door.WAY_IN)) {
                Box lane = door.lane(view.whole(), spec.wayWidth(), longest(spec) + 1);
                EnumFacing side = EnumFacing.byHorizontalIndex(door.side(view.whole()));
                all.add(sideways(lane, side, beside).offset(0, -lane.minY(), 0));
            }
        }
        return all;
    }

    /** The shortest way at an anchor height, or null when there is none. */
    @Nullable
    Way at(int anchorY) {
        Way best = null;
        if (!readable()) {
            return null;
        }
        for (Lane lane : lanes) {
            Way way = lane.search(anchorY, best);
            if (way != null) {
                best = way;
            }
        }
        return best;
    }

    /** Set when land in front of a door could not be read: the spot is refused for that, whatever was found. */
    @Nullable
    FoundSpot unreadable() {
        return unreadable;
    }

    private static int beside(boolean lined) {
        return lined ? 2 : 1;
    }

    private static Box sideways(Box b, EnumFacing direction, int by) {
        return direction.getAxis() == EnumFacing.Axis.X ? Box.between(b.minX(), b.minY(), b.minZ() - by, b.maxX(), b.maxY(), b.maxZ() + by)
                : Box.between(b.minX() - by, b.minY(), b.minZ(), b.maxX() + by, b.maxY(), b.maxZ());
    }

    private static Box forward(Box b, EnumFacing direction, int by) {
        return sideways(b, direction.rotateY(), by);
    }

    /** What a step keeps: its cells, the blocks set around them and one block more. */
    private static Box kept(Box step, EnumFacing direction, boolean lined) {
        Box wide = forward(sideways(step, direction, beside(lined)), direction, 1);
        return Box.between(wide.minX(), wide.minY() - KEPT_UP_AND_DOWN, wide.minZ(), wide.maxX(), wide.maxY() + KEPT_UP_AND_DOWN, wide.maxZ());
    }

    /** What the land in front of one door is, step by step: step 0 is the outer side of the template. */
    private final class Lane {
        final Door door;
        final EnumFacing direction;
        /** The lowest cell of the way beside the door, at step 0, for an anchor at height 0. */
        final int x0;
        final int z0;
        final int floor0;
        final int width = spec.wayWidth();
        final int height = spec.wayHeight();
        final int longest = longest(spec);
        final Slab[] slabs = new Slab[longest + 2];
        final Taken taken;
        @Nullable
        BitSet[] blocked;
        /** Whether a way ends in a cave behind a step, by step and floor height: the same for every anchor height. */
        final Map<Integer, Boolean> caves = new HashMap<>();
        /** The same for the surface. */
        final Map<Integer, Boolean> mouths = new HashMap<>();

        Lane(Door door, Box whole, int anchorX, int anchorZ, Taken taken) {
            this.door = door;
            this.taken = taken;
            this.direction = EnumFacing.byHorizontalIndex(door.side(whole));
            Box first = door.lane(whole, width, 1).offset(anchorX, 0, anchorZ);
            this.x0 = first.minX() - direction.getXOffset();
            this.z0 = first.minZ() - direction.getZOffset();
            this.floor0 = first.minY();
        }

        int x(int step, int side) {
            return x0 + direction.getXOffset() * step + (direction.getAxis() == EnumFacing.Axis.X ? 0 : side);
        }

        int z(int step, int side) {
            return z0 + direction.getZOffset() * step + (direction.getAxis() == EnumFacing.Axis.X ? side : 0);
        }

        /** The column of a step where a player walks. */
        int middle() {
            return (width - 1) / 2;
        }

        /** The heights of a step that any search can ask. */
        int lowestAsked(int step) {
            return Math.max(0, anchorY0 + floor0 - step - DEEPEST_GAP - 2);
        }

        int highestAsked(int step) {
            return Math.min(terrain.usableHeight() - 1, anchorY1 + floor0 + step + height + 2);
        }

        /** Every column that a search can read. */
        Box columns() {
            return Box.between(x(0, -1), 0, z(0, -1), x(longest + 1, width), 0, z(longest + 1, width));
        }

        Slab slab(int step) {
            if (slabs[step] == null) {
                slabs[step] = new Slab(this, step);
            }
            return slabs[step];
        }

        /** The heights of a step that belong to others. */
        BitSet blocked(int step) {
            if (blocked == null) {
                blocked = new BitSet[longest + 2];
                for (int i = 0; i < blocked.length; i++) {
                    blocked[i] = new BitSet();
                }
                boolean lined = spec.wayLining() != null;
                Box all = null;
                for (int i = 1; i <= longest; i++) {
                    Box step1 = Box.between(x(i, 0), lowestAsked(longest), z(i, 0), x(i, width - 1), highestAsked(longest), z(i, width - 1));
                    all = all == null ? step1 : all.union(step1);
                }
                Box asked = kept(all, direction, lined);
                for (Box other : taken.near(asked)) {
                    // Grown by what a step keeps around itself, so a cell inside belongs to a step that would touch the other.
                    Box wide = kept(other, direction, lined);
                    for (int i = 1; i <= longest; i++) {
                        if (wide.sharesColumnsWith(Box.between(x(i, 0), 0, z(i, 0), x(i, width - 1), 0, z(i, width - 1)))) {
                            blocked[i].set(Math.max(0, wide.minY()), Math.max(0, wide.maxY() + 1));
                        }
                    }
                }
            }
            return blocked[step];
        }

        /** Whether a cell of the step can be dug at this height: natural ground or open, no liquid beside it, and nobody else's. */
        boolean free(int step, int y) {
            Slab here = slab(step);
            return here.diggable.get(y) && !blocked(step).get(y) && !here.wet(y) && !slab(step - 1).wet(y) && !slab(step + 1).wet(y);
        }

        /** Whether a player can stand in the step on this floor height. */
        boolean fits(int step, int floor) {
            if (floor <= lowestAsked(step) + DEEPEST_GAP || floor + height >= highestAsked(step)) {
                return false;
            }
            for (int y = floor; y < floor + height; y++) {
                if (!free(step, y)) {
                    return false;
                }
            }
            Slab here = slab(step);
            // A way that may only end in a cave stays under rock; one to the surface is open to the sky where it comes out.
            return here.stands.get(floor) && (longestToSurface > 0 || here.highestRock >= floor + height);
        }

        /** Whether a player walks in there from outside, from the natural ground behind this step, at most one step up. */
        private boolean ground(int x, int floor, int z) {
            return holds(x, floor - 1, z) || terrain.isAir(x, floor - 1, z) && holds(x, floor - 2, z);
        }

        /** Whether the way comes out behind this step on the surface: nothing solid is above the ground there, and no liquid can run in. */
        boolean comesUp(int step, int floor) {
            return mouths.computeIfAbsent(step << 9 | floor, k -> endsOutside(step, floor));
        }

        private boolean endsOutside(int step, int floor) {
            Slab next = slab(step + 1);
            int x = x(step + 1, middle());
            int z = z(step + 1, middle());
            return next.highestRock < floor && passable(x, floor, z) && passable(x, floor + 1, z) && ground(x, floor, z) && naturalGround(x, floor, z)
                    && dry(air(new BlockPos(x, floor, z), direction, DRY, Integer.MAX_VALUE), floor);
        }

        /** Whether that ground is not something built, such as a road or a roof. */
        private boolean naturalGround(int x, int floor, int z) {
            OpenSpace.Cell below = terrain.cell(x, floor - 1, z);
            return natural(below == OpenSpace.Cell.OPEN ? terrain.cell(x, floor - 2, z) : below);
        }

        /** Whether the way comes out in a cave behind this step. */
        boolean comesOut(int step, int floor) {
            return caves.computeIfAbsent(step << 9 | floor, k -> endsInCave(step, floor));
        }

        private boolean endsInCave(int step, int floor) {
            Slab next = slab(step + 1);
            int x = x(step + 1, middle());
            int z = z(step + 1, middle());
            if (next.highestRock < floor + 2 || !terrain.isAir(x, floor, z) || !terrain.isAir(x, floor + 1, z)) {
                return false;
            }
            return ground(x, floor, z) && cave(new BlockPos(x, floor, z), direction);
        }

        /** The shortest way out of this door that is better than the best of the doors before, or null. */
        @Nullable
        Way search(int anchorY, @Nullable Way best) {
            int shorter = best == null ? Integer.MAX_VALUE : best.dug.size() - 1;
            int toCave = Math.min(spec.longestCavePath(), best == null || best.record.kind() == WayIn.Kind.CAVE ? shorter : shorter + 1);
            int toSurface = Math.min(longestToSurface, shorter);
            int most = Math.max(toCave, toSurface);
            int floor = anchorY + floor0;
            if (most < 1 || !fits(1, floor)) {
                return null;
            }
            // How each floor height was reached, by step and by the difference from the floor at the door.
            Reached[][] reached = new Reached[most + 1][2 * most + 1];
            reached[1][most] = Reached.LEVEL;
            for (int step = 1; step <= most; step++) {
                boolean any = false;
                WayIn.Kind end = null;
                int at = 0;
                for (int away = 0; away < step && (end != WayIn.Kind.CAVE); away++) {
                    for (int up = away; up >= -away && end != WayIn.Kind.CAVE; up -= Math.max(1, 2 * away)) {
                        if (reached[step][most + up] != null) {
                            any = true;
                            if (step <= toCave && comesOut(step, floor + up)) {
                                end = WayIn.Kind.CAVE;
                                at = up;
                            } else if (end == null && step <= toSurface && comesUp(step, floor + up)) {
                                end = WayIn.Kind.SURFACE;
                                at = up;
                            }
                        }
                    }
                }
                if (end != null) {
                    return new Way(new WayIn(end, door.name(), direction, spec.wayLining()), dug(reached, step, at, most, floor));
                }
                if (!any || step == most) {
                    return null;
                }
                for (int up = 1 - step; up < step; up++) {
                    if (reached[step][most + up] != null && fits(step + 1, floor + up)) {
                        reached[step + 1][most + up] = Reached.LEVEL;
                    }
                }
                for (int up = 1 - step; up < step; up++) {
                    if (reached[step][most + up] == null) {
                        continue;
                    }
                    // Where the floor changes, the lower of the two steps is dug one block higher, or a player could not jump there.
                    int head = floor + up + height;
                    if (reached[step + 1][most + up + 1] == null && free(step, head) && fits(step + 1, floor + up + 1)) {
                        reached[step + 1][most + up + 1] = Reached.FROM_BELOW;
                    }
                    if (reached[step + 1][most + up - 1] == null && fits(step + 1, floor + up - 1) && free(step + 1, head - 1)) {
                        reached[step + 1][most + up - 1] = Reached.FROM_ABOVE;
                    }
                }
            }
            return null;
        }

        /** The cells of the course that ends at a step and height, from the door on. */
        private List<Box> dug(Reached[][] reached, int last, int up, int middle, int floor) {
            int[] floors = new int[last + 1];
            int at = up;
            for (int step = last; step >= 1; step--) {
                floors[step] = floor + at;
                Reached how = reached[step][middle + at];
                at += how == Reached.FROM_BELOW ? -1 : how == Reached.FROM_ABOVE ? 1 : 0;
            }
            List<Box> cells = new ArrayList<>();
            for (int step = 1; step <= last; step++) {
                boolean higherBeside = step > 1 && floors[step - 1] > floors[step] || step < last && floors[step + 1] > floors[step];
                cells.add(Box.between(x(step, 0), floors[step], z(step, 0), x(step, width - 1), floors[step] + height - 1 + (higherBeside ? 1 : 0),
                        z(step, width - 1)));
            }
            return cells;
        }
    }

    /** How a search came to a floor height from the step before. */
    private enum Reached {
        LEVEL, FROM_BELOW, FROM_ABOVE
    }

    /** What the search asks of one step of a lane, for every height that can matter there. */
    private final class Slab {
        /** Heights at which every cell between the walls is natural ground or open. */
        final BitSet diggable = new BitSet();
        /** Heights at which a cell between the walls or one beside them is a liquid. */
        private final BitSet liquid = new BitSet();
        /** Floor heights with ground under every cell, at most {@link #DEEPEST_GAP} blocks deeper. */
        final BitSet stands = new BitSet();
        /** The highest block of ground in the column a player walks in. */
        final int highestRock;

        Slab(Lane lane, int step) {
            int low = lane.lowestAsked(step);
            int high = lane.highestAsked(step);
            diggable.set(low, high + 1);
            stands.set(low, high + 1);
            for (int side = -1; side <= lane.width; side++) {
                int x = lane.x(step, side);
                int z = lane.z(step, side);
                boolean between = side >= 0 && side < lane.width;
                int ground = Integer.MIN_VALUE / 2;
                for (int y = low; y <= high; y++) {
                    if (between && y - 1 - ground > DEEPEST_GAP) {
                        stands.clear(y);
                    }
                    OpenSpace.Cell cell = terrain.cell(x, y, z);
                    if (cell == OpenSpace.Cell.WATER || cell == OpenSpace.Cell.LAVA) {
                        liquid.set(y);
                    }
                    if (between) {
                        if (!natural(cell)) {
                            diggable.clear(y);
                        }
                        if (holds(x, y, z)) {
                            ground = y;
                        }
                    }
                }
            }
            int top = terrain.buildHeight() - 1;
            int x = lane.x(step, lane.middle());
            int z = lane.z(step, lane.middle());
            while (top > low && !solid(terrain.cell(x, top, z))) {
                top--;
            }
            highestRock = top;
        }

        /** Whether a liquid lies at this height or one block above or below it. */
        boolean wet(int y) {
            int next = liquid.nextSetBit(Math.max(0, y - 1));
            return next >= 0 && next <= y + 1;
        }
    }

    /** What a way may be dug through. */
    static boolean natural(OpenSpace.Cell cell) {
        return cell == OpenSpace.Cell.OPEN || cell == OpenSpace.Cell.ROCK || cell == OpenSpace.Cell.LOOSE;
    }

    private static boolean solid(OpenSpace.Cell cell) {
        return cell == OpenSpace.Cell.ROCK || cell == OpenSpace.Cell.LOOSE || cell == OpenSpace.Cell.OTHER;
    }

    private boolean holds(int x, int y, int z) {
        return UndergroundFit.holds(terrain::undergroundKind, x, y, z);
    }

    /**
     * Whether a way that ends before this block of air comes out in a cave: an open space that is large enough in front of
     * the end, where the way sets no blocks, and dry around it. Follows the space only in chunks that were read for the lanes.
     */
    private boolean cave(BlockPos end, EnumFacing out) {
        Set<BlockPos> near = air(end, out, DRY, Integer.MAX_VALUE);
        return dry(near, end.getY()) && (near.size() >= CAVE_AIR || air(end, out, Integer.MAX_VALUE, CAVE_AIR).size() >= CAVE_AIR);
    }

    /** Whether no liquid can run in through any of these blocks of air. */
    private boolean dry(Set<BlockPos> air, int floor) {
        for (BlockPos at : air) {
            if (floods(at, floor)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a liquid beside a block of air, not lower than the floor, can run in there; or one above it, held up by sand or gravel only. */
    private boolean floods(BlockPos at, int floor) {
        for (EnumFacing side : EnumFacing.VALUES) {
            BlockPos to = at.offset(side);
            if (to.getY() >= floor && known(to) && liquid(to)) {
                return true;
            }
        }
        BlockPos above = at.up();
        while (terrain.cell(above.getX(), above.getY(), above.getZ()) == OpenSpace.Cell.LOOSE) {
            above = above.up();
        }
        return liquid(above);
    }

    /** Whether a player walks through: air, or a plant or a layer of snow. */
    private boolean passable(int x, int y, int z) {
        return terrain.isAir(x, y, z) || terrain.cell(x, y, z) == OpenSpace.Cell.OPEN && !terrain.block(x, y, z).getMaterial().blocksMovement();
    }

    private boolean liquid(BlockPos at) {
        OpenSpace.Cell cell = terrain.cell(at.getX(), at.getY(), at.getZ());
        return cell == OpenSpace.Cell.WATER || cell == OpenSpace.Cell.LAVA;
    }

    private boolean known(BlockPos at) {
        return known.contains(ChunkPos.asLong(at.getX() >> 4, at.getZ() >> 4));
    }

    /** The blocks of air that hang together with one in front of the end of a way, none further than {@code around}, until there are {@code most}. */
    private Set<BlockPos> air(BlockPos start, EnumFacing out, int around, int most) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        seen.add(start);
        next.add(start);
        while (!next.isEmpty() && seen.size() < most) {
            BlockPos at = next.poll();
            for (EnumFacing side : EnumFacing.VALUES) {
                BlockPos to = at.offset(side);
                int x = to.getX() - start.getX();
                int z = to.getZ() - start.getZ();
                boolean inside = x * out.getXOffset() + z * out.getZOffset() >= 0
                        && Math.max(Math.max(Math.abs(x), Math.abs(z)), Math.abs(to.getY() - start.getY())) <= around;
                if (inside && !seen.contains(to) && known(to) && terrain.isAir(to.getX(), to.getY(), to.getZ())) {
                    seen.add(to);
                    next.add(to);
                }
            }
        }
        return seen;
    }
}
