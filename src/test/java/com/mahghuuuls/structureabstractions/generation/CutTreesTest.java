package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.BlockLeaves;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.math.BlockPos;

class CutTreesTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static final IBlockState LOG = Blocks.LOG.getDefaultState();
    /** A leaf as the game generates it in a tree: decaying, its decay check not set. */
    private static final IBlockState LEAF = Blocks.LEAVES.getDefaultState().withProperty(BlockLeaves.CHECK_DECAY, false);
    private static final IBlockState MARKED = LEAF.withProperty(BlockLeaves.CHECK_DECAY, true);
    private static final IBlockState PLAYER_LEAF = LEAF.withProperty(BlockLeaves.DECAYABLE, false);
    private static final IBlockState DIRT = Blocks.DIRT.getDefaultState();
    private static final IBlockState BRICK = Blocks.STONEBRICK.getDefaultState();

    /** A small world: every block not set is air; blocks with x above {@code maxX} cannot be read, as outside the columns. */
    private static final class World implements CutTrees.Access {
        final Map<BlockPos, IBlockState> blocks = new HashMap<>();
        final int maxX;
        int writesOutside;

        World(int maxX) {
            this.maxX = maxX;
        }

        void put(int x, int y, int z, IBlockState state) {
            blocks.put(new BlockPos(x, y, z), state);
        }

        IBlockState at(int x, int y, int z) {
            IBlockState s = blocks.get(new BlockPos(x, y, z));
            return s == null ? Blocks.AIR.getDefaultState() : s;
        }

        @Override
        @Nullable
        public IBlockState get(int x, int y, int z) {
            return x > maxX || y < 0 || y > 255 ? null : at(x, y, z);
        }

        @Override
        public void set(int x, int y, int z, IBlockState state) {
            if (x > maxX) {
                writesOutside++;
            }
            if (state.getBlock() == Blocks.AIR) {
                blocks.remove(new BlockPos(x, y, z));
            } else {
                blocks.put(new BlockPos(x, y, z), state);
            }
        }

        /** A tree on dirt at x, z: a trunk from y 1 to {@code top}, leaves in a square of radius 2 over its top three layers. */
        void tree(int x, int z, int top, IBlockState leaf) {
            put(x, 0, z, DIRT);
            for (int y = 1; y <= top; y++) {
                put(x, y, z, LOG);
            }
            for (int y = top - 2; y <= top + 1; y++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        if ((dx != 0 || dz != 0 || y > top) && !blocks.containsKey(new BlockPos(x + dx, y, z + dz))) {
                            put(x + dx, y, z + dz, leaf);
                        }
                    }
                }
            }
        }

        /** Clears y {@code from} to {@code to} of column x, z, as a clear space does, and returns the logs it removed. */
        List<BlockPos> clear(int x, int z, int from, int to) {
            List<BlockPos> cut = new ArrayList<>();
            for (int y = from; y <= to; y++) {
                if (BlockKinds.treeWood(at(x, y, z))) {
                    cut.add(new BlockPos(x, y, z));
                }
                blocks.remove(new BlockPos(x, y, z));
            }
            return cut;
        }

        int count(IBlockState state) {
            return (int) blocks.values().stream().filter(s -> s == state).count();
        }
    }

    @Test
    void theTopOfACutTreeAndItsLeavesAreRemoved() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        List<BlockPos> cut = w.clear(0, 0, 2, 4);
        CutTrees.Result r = CutTrees.remove(w, cut);
        assertEquals(LOG, w.at(0, 1, 0), "the stump below the clear space stands on ground and stays");
        for (int y = 5; y <= 9; y++) {
            assertEquals(Blocks.AIR.getDefaultState(), w.at(0, y, 0), "the trunk above the cut is removed at y " + y);
        }
        assertEquals(0, w.count(LEAF), "no leaf is kept by a log any more");
        assertEquals(0, w.count(MARKED));
        assertEquals(0, r.leavesMarked);
        assertEquals(5, r.wood);
        assertEquals(0, r.groupsAtEdge);
        assertFalse(r.stopped);
    }

    @Test
    void aStandingTreeBesideTheCutOneKeepsItsLogsAndLeaves() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // Its leaves touch the cut tree's leaves; one of its logs touches the cut tree's trunk on a diagonal too.
        w.tree(4, 0, 9, LEAF);
        w.put(1, 8, 1, LOG);
        w.put(2, 8, 1, LOG);
        w.put(3, 8, 1, LOG);
        Map<BlockPos, IBlockState> before = new HashMap<>(w.blocks);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        for (int y = 1; y <= 9; y++) {
            assertEquals(LOG, w.at(4, y, 0), "the standing trunk stays at y " + y);
        }
        assertEquals(LOG, w.at(1, 8, 1), "a branch joined to the standing tree stays, and so does the top it joins");
        assertEquals(LOG, w.at(0, 9, 0));
        assertTrue(r.groupsStanding >= 1);
        // Every leaf within 4 steps through leaves of a log still there stays.
        for (Map.Entry<BlockPos, IBlockState> e : before.entrySet()) {
            if (e.getValue() == LEAF && e.getKey().getX() >= 2) {
                assertEquals(LEAF, w.at(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ()), "leaf of the standing tree at " + e.getKey());
            }
        }
        assertEquals(0, r.leavesMarked, "a leaf a log holds gets no decay check");
    }

    @Test
    void nothingOutsideTheColumnsNorATemplateBlockNorAPlayersLeafChanges() {
        // The columns end at x 2: the cut tree's branch goes on past them.
        World w = new World(2);
        w.tree(0, 0, 9, PLAYER_LEAF);
        w.put(1, 8, 0, LOG);
        w.put(2, 8, 0, LOG);
        w.put(3, 8, 0, LOG);
        w.put(4, 8, 0, LOG);
        w.put(0, 12, 0, BRICK);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(0, w.writesOutside, "nothing is written outside the columns");
        assertEquals(LOG, w.at(3, 8, 0), "the part of the branch outside the columns stays");
        assertEquals(LOG, w.at(4, 8, 0));
        assertEquals(Blocks.AIR.getDefaultState(), w.at(2, 8, 0), "the part inside, which stands on nothing, is removed");
        assertEquals(1, r.groupsAtEdge);
        assertEquals(BRICK, w.at(0, 12, 0), "a block that is no tree stays");
        assertTrue(w.count(PLAYER_LEAF) > 0 && w.count(PLAYER_LEAF) == (int) w.blocks.values().stream().filter(s -> s.getMaterial()
                == net.minecraft.block.material.Material.LEAVES).count(), "leaves that do not decay stay");
    }

    @Test
    void aLeafNextToBlocksThatCannotBeReadStays() {
        World w = new World(2);
        w.tree(0, 0, 9, LEAF);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(MARKED, w.at(2, 8, 0), "a log may lie past the columns, so a leaf at their edge stays, with the game's decay check");
        assertNull(w.get(3, 8, 0));
        assertTrue(r.leavesMarked > 0);
        assertEquals(r.leavesMarked, w.count(MARKED), "only leaves kept for that reason are marked");
        assertEquals(Blocks.AIR.getDefaultState(), w.at(-2, 8, 0), "a leaf with no log within reach is removed");
    }

    @Test
    void theCapOfACutHugeMushroomIsRemoved() {
        World w = new World(1000);
        IBlockState stem = Blocks.BROWN_MUSHROOM_BLOCK.getDefaultState();
        w.put(0, 0, 0, DIRT);
        for (int y = 1; y <= 6; y++) {
            w.put(0, y, 0, stem);
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                w.put(dx, 7, dz, stem);
            }
        }
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 3));
        assertEquals(stem, w.at(0, 1, 0), "the stem below stands on ground");
        assertEquals(Blocks.AIR.getDefaultState(), w.at(1, 7, 1), "the cap is removed");
        assertEquals(3 + 9, r.wood);
    }

    @Test
    void aSearchPastItsBoundRemovesNothingMore() {
        World w = new World(1000);
        w.put(0, 0, 0, DIRT);
        w.put(0, 1, 0, LOG);
        // A floating block of logs larger than the bound, joined to the cut trunk.
        int side = 33;
        for (int x = 0; x < side; x++) {
            for (int y = 3; y < 3 + side; y++) {
                for (int z = 0; z < side; z++) {
                    w.put(x, y, z, LOG);
                }
            }
        }
        w.put(0, 2, 0, LOG);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 2));
        assertTrue(r.stopped);
        assertEquals(0, r.wood);
        assertEquals(LOG, w.at(10, 10, 10));
    }
}
