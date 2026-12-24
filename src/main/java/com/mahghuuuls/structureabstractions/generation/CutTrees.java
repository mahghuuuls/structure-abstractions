package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.Block;
import net.minecraft.block.BlockCocoa;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/**
 * Takes away what a clear space cut loose from a tree or a huge mushroom. When a build clears its
 * clear spaces it records each tree block it removed: logs, huge mushroom blocks and leaves. From
 * the removed logs and huge mushroom blocks this finds every group of them connected, also on a
 * diagonal; a group with no block standing on ground is removed, unless a block of it lies in the
 * rock that an underground structure keeps closed, where wood stands for rock. Then each leaf block the game
 * generated within {@value #LEAF_REACH} blocks of a tree block the clear spaces removed or of a block of a removed group is judged as the game's leaf
 * decay judges it: with no log {@value #LEAF_REACH} or fewer steps away through leaves, it is
 * removed; when only a block that cannot be read may hold it, it gets the game's decay check
 * instead, so the game's leaf decay judges it once it can read those blocks. Last, a snow layer that lay on a removed tree block, a cocoa pod that hung on one and a
 * vine side that hung on one are taken away, as the game takes them away when their support goes.
 * This placement's template blocks are not written yet when this runs, and leaves a player placed do not
 * decay, so neither is removed.
 *
 * <p>It reads and writes only through an {@link Access}, which answers for the build's
 * {@link Region} (the columns the build writes, without its preserve spaces) and for loaded chunks
 * only, so nothing outside them is read, written or loaded. A tree part outside those columns or
 * inside a preserve space stays, and the part inside is judged by what lies inside. A block
 * that cannot be read may be a log, so a leaf it may hold stays, with the decay check. The game
 * itself, on a removal, also gives the decay check to leaves near a removed log or leaf when it
 * finds their area loaded, but a build in population cannot count on that.
 */
final class CutTrees {

    /** How far, in steps through leaves, a log keeps a leaf: the game's leaf decay distance. */
    static final int LEAF_REACH = 4;

    /**
     * Most blocks the group search looks at in one build. A forest of large trees cut by a large
     * clear space stays well below it; past it no more groups are removed, so the search never runs
     * long and never judges a group it did not see whole. The leaves, snow layers, cocoa pods and
     * vines near the blocks already removed are still judged.
     */
    static final int MOST_BLOCKS = 32768;

    private static final IBlockState AIR = Blocks.AIR.getDefaultState();
    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private CutTrees() {
    }

    /** The world as one build may see and change it. */
    interface Access {
        /** The block, or null when it lies outside the build's {@link Region} or in a chunk that is not loaded. */
        @Nullable
        IBlockState get(int x, int y, int z);

        /** Whether the block lies in the rock that the structure keeps closed around itself. */
        boolean inRock(int x, int y, int z);

        /** Sets the block; only asked for a block that {@link #get} answered. */
        void set(int x, int y, int z, IBlockState state);

        /** The world the blocks are asked about, for the game's rule of which blocks hold leaves and are leaves; may be null in a test. */
        @Nullable
        IBlockAccess blocks();
    }

    /**
     * The blocks one build may read and change for its cut trees: the columns it writes, within the
     * world's height, without its preserve spaces, whose world blocks stay as they are. A block
     * outside the region is one that cannot be read. The rock is the structure's own shell and cover, empty for a structure that is not underground.
     */
    static final class Region {
        private final Box columns;
        private final VolumeSet preserve;
        private final VolumeSet rock;

        Region(Box columns, VolumeSet preserve, VolumeSet rock) {
            this.columns = columns;
            this.preserve = preserve;
            this.rock = rock;
        }

        boolean inRock(int x, int y, int z) {
            return rock.contains(x, y, z);
        }

        boolean contains(int x, int y, int z) {
            return y >= 0 && y <= 255 && x >= columns.minX() && x <= columns.maxX() && z >= columns.minZ() && z <= columns.maxZ()
                    && !preserve.contains(x, y, z);
        }
    }

    /** The tree blocks a build's clear step removed. */
    static final class Cut {
        final List<BlockPos> wood = new ArrayList<>();
        final List<BlockPos> leaves = new ArrayList<>();

        /** Records a block the clear step removes when it is a tree block: a log, a huge mushroom block or a leaf. */
        void add(BlockPos pos, IBlockState removed, @Nullable IBlockAccess blocks) {
            if (BlockKinds.treeWood(removed)) {
                wood.add(pos.toImmutable());
            } else if (BlockKinds.leaves(removed, blocks, pos)) {
                leaves.add(pos.toImmutable());
            }
        }

        boolean isEmpty() {
            return wood.isEmpty() && leaves.isEmpty();
        }
    }

    /** What one call removed and left. */
    static final class Result {
        /** Logs and huge mushroom blocks removed. */
        int wood;
        /** Leaf blocks removed. */
        int leaves;
        /** Leaf blocks kept only for a block that cannot be read, given the game's decay check. */
        int leavesMarked;
        /** Snow layers, cocoa pods and vines removed, and vines that lost a side. */
        int attached;
        /** Groups next to a cut that stand on ground, left as they are. */
        int groupsStanding;
        /** Groups removed that touch a block the build may not read (past its columns, in a preserve space, beyond the world's height, unloaded), where that part stays. */
        int groupsAtEdge;
        /** True when the search stopped at {@link #MOST_BLOCKS}; the groups not yet judged were left. */
        boolean stopped;
    }

    /**
     * Removes what the cut tree blocks held up.
     *
     * @param cut the tree blocks the clear spaces removed; they are air now
     */
    static Result remove(Access world, Cut cut) {
        Result result = new Result();
        if (cut.isEmpty()) {
            return result;
        }
        List<BlockPos> removed = new ArrayList<>(cut.wood);
        removed.addAll(cut.leaves);
        removed.addAll(removeGroups(world, cut.wood, result));
        removed.addAll(removeLeaves(world, removed, result));
        removeAttached(world, removed, result);
        return result;
    }

    /** Removes the groups of wood connected to the cut wood that rest on no ground; returns their blocks. */
    private static List<BlockPos> removeGroups(Access world, List<BlockPos> cut, Result result) {
        List<BlockPos> removed = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>(cut);
        int looked = 0;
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
                        return removed;
                    }
                    BlockPos at = queue.poll();
                    group.add(at);
                    IBlockState below = world.get(at.getX(), at.getY() - 1, at.getZ());
                    // Under it, a block that cannot be read is taken as ground, so the group stays.
                    if (below == null || BlockKinds.ground(below) || world.inRock(at.getX(), at.getY(), at.getZ())) {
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
        return removed;
    }

    /**
     * Removes each generated leaf within {@value #LEAF_REACH} blocks of a removed block that no
     * log keeps: no log is {@value #LEAF_REACH} or fewer steps away through leaves. A block that
     * cannot be read may be a log, so a leaf it may keep stays and gets the decay check. The search box reaches twice that
     * far from the removed blocks, so every log that could keep one of those leaves lies inside it.
     * Returns the leaves removed.
     */
    private static List<BlockPos> removeLeaves(Access world, List<BlockPos> removed, Result result) {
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
        for (int i = 0; i < size; i++) {
            states[i] = world.get(x0 + i % sx, y0 + (i / sx) % sy, z0 + i / (sx * sy));
        }
        IBlockAccess blocks = world.blocks();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean[] holds = new boolean[size];
        boolean[] leaf = new boolean[size];
        for (int i = 0; i < size; i++) {
            IBlockState s = states[i];
            if (s != null) {
                pos.setPos(x0 + i % sx, y0 + (i / sx) % sy, z0 + i / (sx * sy));
                holds[i] = BlockKinds.keepsLeaves(s, blocks, pos);
                leaf[i] = BlockKinds.leaves(s, blocks, pos);
            }
        }
        int[] byLogs = steps(states, holds, leaf, false, sx, sy, sz);
        int[] mayBe = steps(states, holds, leaf, true, sx, sy, sz);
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
        List<BlockPos> gone = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (!near[i] || byLogs[i] >= 0 || states[i] == null || !BlockKinds.generatedLeaves(states[i])) {
                continue;
            }
            int x = x0 + i % sx, y = y0 + (i / sx) % sy, z = z0 + i / (sx * sy);
            if (mayBe[i] < 0) {
                world.set(x, y, z, AIR);
                gone.add(new BlockPos(x, y, z));
            } else if (!BlockKinds.decayChecked(states[i])) {
                world.set(x, y, z, BlockKinds.withDecayCheck(states[i]));
                result.leavesMarked++;
            }
        }
        result.leaves += gone.size();
        return gone;
    }

    /**
     * The steps through leaves from each block of the box to the nearest block that holds leaves,
     * up to {@value #LEAF_REACH}; -1 where none is that near. With {@code unknownHolds}, a block
     * that cannot be read counts as one that holds leaves.
     */
    private static int[] steps(IBlockState[] states, boolean[] holds, boolean[] leaf, boolean unknownHolds, int sx, int sy, int sz) {
        int size = states.length;
        int[] steps = new int[size];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < size; i++) {
            if (unknownHolds && states[i] == null || holds[i]) {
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
            for (int[] d : SIDES) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) {
                    continue;
                }
                int n = nx + ny * sx + nz * sx * sy;
                if (steps[n] < 0 && leaf[n]) {
                    steps[n] = steps[i] + 1;
                    queue.add(n);
                }
            }
        }
        return steps;
    }

    /**
     * Takes away a snow layer that lay on a removed block, a cocoa pod that hung on one, and a
     * vine's side that hung on one, the vine itself when no side is left; a vine side also stays
     * while the vine above has that side, as the game keeps it. A block that cannot be read counts
     * as support.
     */
    private static void removeAttached(Access world, List<BlockPos> removed, Result result) {
        Set<BlockPos> gone = new HashSet<>(removed);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos p : removed) {
            queue.add(p.up());
            queue.add(p.down());
            for (EnumFacing f : EnumFacing.Plane.HORIZONTAL) {
                queue.add(p.offset(f));
            }
        }
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            if (gone.contains(at)) {
                continue;
            }
            IBlockState state = world.get(at.getX(), at.getY(), at.getZ());
            if (state == null) {
                continue;
            }
            Block block = state.getBlock();
            IBlockState now = state;
            if (block instanceof BlockSnow) {
                if (gone.contains(at.down())) {
                    now = AIR;
                }
            } else if (block instanceof BlockCocoa) {
                if (gone.contains(at.offset(state.getValue(BlockCocoa.FACING)))) {
                    now = AIR;
                }
            } else if (block instanceof BlockVine) {
                now = vineAfter(world, at, state, gone);
            }
            if (now == state) {
                continue;
            }
            world.set(at.getX(), at.getY(), at.getZ(), now);
            result.attached++;
            if (now == AIR) {
                gone.add(at);
            }
            // A vine below may have hung on this one, and a snow layer above may have lain on it.
            queue.add(at.down());
            queue.add(at.up());
        }
    }

    /** The vine with each side whose support is gone taken off; air when no side is left. */
    private static IBlockState vineAfter(Access world, BlockPos at, IBlockState vine, Set<BlockPos> gone) {
        IBlockState above = world.get(at.getX(), at.getY() + 1, at.getZ());
        IBlockState now = vine;
        boolean anySide = false;
        boolean hadSide = false;
        for (EnumFacing f : EnumFacing.Plane.HORIZONTAL) {
            PropertyBool side = BlockVine.getPropertyFor(f);
            if (!vine.getValue(side)) {
                continue;
            }
            hadSide = true;
            BlockPos on = at.offset(f);
            IBlockState support = world.get(on.getX(), on.getY(), on.getZ());
            boolean held = !gone.contains(on) && (support == null || support.getMaterial() != Material.AIR);
            boolean hangs = above == null || (above.getBlock() instanceof BlockVine && above.getValue(side));
            if (held || hangs) {
                anySide = true;
            } else {
                now = now.withProperty(side, false);
            }
        }
        if (!hadSide) {
            // A vine with no side hangs on the block above it. The saved state never says so: the game
            // works out that part of a vine only when asked for the shown state, so it is not read here.
            return gone.contains(at.up()) ? AIR : vine;
        }
        return anySide ? now : AIR;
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
