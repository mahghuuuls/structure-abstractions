package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;

/**
 * Takes away what a clear space cut loose from a tree or a huge mushroom. When a build clears its
 * clear spaces it records each log and huge mushroom block it removed. From those blocks this
 * finds every group of logs and huge mushroom blocks connected to them, also on a diagonal. A
 * group with no block standing on ground is removed. Then each leaf block the game generated that
 * is left with no log within {@value #LEAF_REACH} steps through leaves, the game's own leaf decay
 * rule, is removed too, near the removed blocks only. Template blocks are not written yet when
 * this runs, and leaves a player placed do not decay, so neither is removed.
 *
 * <p>It reads and writes only through an {@link Access}, which answers for the columns the build
 * writes and for loaded chunks only, so nothing outside them is read, written or loaded. A tree
 * part outside those columns stays, and the part inside is judged by what lies inside. Where a
 * search reaches beyond them for a leaf, the unknown block may be a log, so such a leaf stays; when
 * no log it can read holds that leaf, it gets the game's decay check, and the game's own leaf decay
 * removes it later if nothing holds it.
 */
final class CutTrees {

    /** How far, in steps through leaves, a log keeps a leaf: the game's leaf decay distance. */
    static final int LEAF_REACH = 4;

    /**
     * Most blocks the group search looks at in one build. A forest of large trees cut by a large
     * clear space stays well below it; past it nothing more is removed, so the search never runs
     * long and never judges a group it did not see whole.
     */
    static final int MOST_BLOCKS = 32768;

    private static final IBlockState AIR = Blocks.AIR.getDefaultState();

    private CutTrees() {
    }

    /** The world as one build may see and change it. */
    interface Access {
        /** The block, or null when it lies outside the build's columns, outside the world's height, or in a chunk that is not loaded. */
        @Nullable
        IBlockState get(int x, int y, int z);

        /** Sets the block; only asked for a block that {@link #get} answered. */
        void set(int x, int y, int z, IBlockState state);
    }

    /** What one call removed and left. */
    static final class Result {
        /** Logs and huge mushroom blocks removed. */
        int wood;
        /** Leaf blocks removed. */
        int leaves;
        /** Leaf blocks kept only because a block beyond the columns may hold them, given the game's decay check. */
        int leavesMarked;
        /** Groups next to a cut that stand on ground, left as they are. */
        int groupsStanding;
        /** Groups removed that reach beyond the build's columns, where their outer part stays. */
        int groupsAtEdge;
        /** True when the search stopped at {@link #MOST_BLOCKS}; the groups not yet judged were left. */
        boolean stopped;
    }

    /**
     * Removes what the cut blocks held up.
     *
     * @param cut the logs and huge mushroom blocks the clear spaces removed; they are air now
     */
    static Result remove(Access world, List<BlockPos> cut) {
        Result result = new Result();
        if (cut.isEmpty()) {
            return result;
        }
        Set<BlockPos> seen = new HashSet<>(cut);
        List<BlockPos> removed = new ArrayList<>(cut);
        int looked = 0;
        search:
        for (BlockPos from : cut) {
            for (BlockPos start : around(from)) {
                if (seen.contains(start) || !BlockKinds.treeWood(world.get(start.getX(), start.getY(), start.getZ()))) {
                    continue;
                }
                List<BlockPos> group = new ArrayList<>();
                boolean standing = false;
                boolean atEdge = false;
                ArrayDeque<BlockPos> queue = new ArrayDeque<>();
                seen.add(start);
                queue.add(start);
                while (!queue.isEmpty()) {
                    if (++looked > MOST_BLOCKS) {
                        result.stopped = true;
                        break search;
                    }
                    BlockPos at = queue.poll();
                    group.add(at);
                    IBlockState below = world.get(at.getX(), at.getY() - 1, at.getZ());
                    // Under it, a block that cannot be read is taken as ground, so the group stays.
                    if (below == null || BlockKinds.ground(below)) {
                        standing = true;
                    }
                    for (BlockPos next : around(at)) {
                        if (seen.contains(next)) {
                            continue;
                        }
                        IBlockState state = world.get(next.getX(), next.getY(), next.getZ());
                        if (state == null) {
                            atEdge = true;
                        } else if (BlockKinds.treeWood(state)) {
                            seen.add(next);
                            queue.add(next);
                        }
                    }
                }
                if (standing) {
                    result.groupsStanding++;
                    continue;
                }
                for (BlockPos at : group) {
                    world.set(at.getX(), at.getY(), at.getZ(), AIR);
                }
                removed.addAll(group);
                result.wood += group.size();
                if (atEdge) {
                    result.groupsAtEdge++;
                }
            }
        }
        removeLeaves(world, removed, result);
        return result;
    }

    /**
     * Removes each generated leaf within {@value #LEAF_REACH} blocks of a removed block that no
     * log keeps: no log is {@value #LEAF_REACH} or fewer steps away through leaves. A block that
     * cannot be read may be a log: a leaf it may keep stays, and when no log it can read keeps
     * that leaf, the leaf gets the game's decay check. The search box reaches twice that far from
     * the removed blocks, so every log that could keep one of those leaves lies inside it.
     */
    private static void removeLeaves(Access world, List<BlockPos> removed, Result result) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : removed) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        int reach = 2 * LEAF_REACH;
        int x0 = minX - reach, y0 = minY - reach, z0 = minZ - reach;
        int sx = maxX - minX + 2 * reach + 1, sy = maxY - minY + 2 * reach + 1, sz = maxZ - minZ + 2 * reach + 1;
        int size = sx * sy * sz;
        IBlockState[] states = new IBlockState[size];
        boolean[] unknown = new boolean[size];
        for (int i = 0; i < size; i++) {
            states[i] = world.get(x0 + i % sx, y0 + (i / sx) % sy, z0 + i / (sx * sy));
            unknown[i] = states[i] == null;
        }
        int[] byLogs = steps(states, unknown, false, sx, sy, sz);
        int[] mayBe = steps(states, unknown, true, sx, sy, sz);
        boolean[] near = new boolean[size];
        for (BlockPos p : removed) {
            for (int dz = -LEAF_REACH; dz <= LEAF_REACH; dz++) {
                for (int dy = -LEAF_REACH; dy <= LEAF_REACH; dy++) {
                    for (int dx = -LEAF_REACH; dx <= LEAF_REACH; dx++) {
                        near[(p.getX() + dx - x0) + (p.getY() + dy - y0) * sx + (p.getZ() + dz - z0) * sx * sy] = true;
                    }
                }
            }
        }
        for (int i = 0; i < size; i++) {
            if (!near[i] || unknown[i] || byLogs[i] >= 0 || !BlockKinds.generatedLeaves(states[i])) {
                continue;
            }
            int x = x0 + i % sx, y = y0 + (i / sx) % sy, z = z0 + i / (sx * sy);
            if (mayBe[i] < 0) {
                world.set(x, y, z, AIR);
                result.leaves++;
            } else if (!BlockKinds.decayChecked(states[i])) {
                world.set(x, y, z, BlockKinds.withDecayCheck(states[i]));
                result.leavesMarked++;
            }
        }
    }

    /**
     * The steps through leaves from each block of the box to the nearest log, up to
     * {@value #LEAF_REACH}; -1 where none is that near. With {@code unknownHolds}, a block that
     * cannot be read counts as a log.
     */
    private static int[] steps(IBlockState[] states, boolean[] unknown, boolean unknownHolds, int sx, int sy, int sz) {
        int size = states.length;
        int[] steps = new int[size];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < size; i++) {
            if (unknown[i] ? unknownHolds : BlockKinds.keepsLeaves(states[i])) {
                steps[i] = 0;
                queue.add(i);
            } else {
                steps[i] = -1;
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            if (steps[i] >= LEAF_REACH) {
                continue;
            }
            int x = i % sx, y = (i / sx) % sy, z = i / (sx * sy);
            int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : sides) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) {
                    continue;
                }
                int n = nx + ny * sx + nz * sx * sy;
                if (steps[n] < 0 && !unknown[n] && BlockKinds.leaves(states[n])) {
                    steps[n] = steps[i] + 1;
                    queue.add(n);
                }
            }
        }
        return steps;
    }

    /** The 26 blocks around a block. */
    private static List<BlockPos> around(BlockPos p) {
        List<BlockPos> list = new ArrayList<>(26);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dy != 0 || dz != 0) {
                        list.add(p.add(dx, dy, dz));
                    }
                }
            }
        }
        return list;
    }
}
