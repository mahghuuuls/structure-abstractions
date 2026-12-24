package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockVine;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

class CutTreesTest {

    // The block constants below need the game's registries, so they are set up before them.
    static {
        Bootstrap.register();
    }

    private static final IBlockState AIR = Blocks.AIR.getDefaultState();
    private static final IBlockState LOG = Blocks.LOG.getDefaultState();
    /** A leaf as the game generates it in a tree: decaying, its decay check not set. */
    private static final IBlockState LEAF = Blocks.LEAVES.getDefaultState().withProperty(BlockLeaves.CHECK_DECAY, false);
    private static final IBlockState PLAYER_LEAF = LEAF.withProperty(BlockLeaves.DECAYABLE, false);
    private static final IBlockState DIRT = Blocks.DIRT.getDefaultState();
    private static final IBlockState BRICK = Blocks.STONEBRICK.getDefaultState();
    private static final IBlockState SNOW = Blocks.SNOW_LAYER.getDefaultState();
    /** A vine on the north face of the block south of it. */
    private static final IBlockState VINE_ON_SOUTH = Blocks.VINE.getDefaultState().withProperty(BlockVine.SOUTH, true);

    /**
     * A small world: every block not set is air; the build's region is the columns with x up to
     * {@code maxX}, without the preserve space, and a block outside it cannot be read.
     */
    private static final class World implements CutTrees.Access {
        final Map<BlockPos, IBlockState> blocks = new HashMap<>();
        final int maxX;
        CutTrees.Region region;
        int writesOutside;

        World(int maxX) {
            this.maxX = maxX;
            this.region = new CutTrees.Region(Box.between(-1000, 0, -1000, maxX, 255, 1000), VolumeSet.empty(), VolumeSet.empty());
        }

        void preserve(Box box) {
            region = new CutTrees.Region(Box.between(-1000, 0, -1000, maxX, 255, 1000), VolumeSet.of(box), VolumeSet.empty());
        }

        void put(int x, int y, int z, IBlockState state) {
            blocks.put(new BlockPos(x, y, z), state);
        }

        IBlockState at(int x, int y, int z) {
            IBlockState s = blocks.get(new BlockPos(x, y, z));
            return s == null ? AIR : s;
        }

        @Override
        @Nullable
        public IBlockState get(int x, int y, int z) {
            return region.contains(x, y, z) ? at(x, y, z) : null;
        }

        @Override
        public boolean inRock(int x, int y, int z) {
            return region.inRock(x, y, z);
        }

        @Override
        public void set(int x, int y, int z, IBlockState state) {
            if (!region.contains(x, y, z)) {
                writesOutside++;
            }
            if (state.getBlock() == Blocks.AIR) {
                blocks.remove(new BlockPos(x, y, z));
            } else {
                blocks.put(new BlockPos(x, y, z), state);
            }
        }

        @Override
        @Nullable
        public IBlockAccess blocks() {
            return null;
        }

        /** A tree on dirt at x, z: a trunk from y 1 to {@code top}, leaves in a square of radius 2 over its top three layers and above it. */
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

        /** Clears y {@code from} to {@code to} of column x, z, as a clear space does, and returns the tree blocks it removed. */
        CutTrees.Cut clear(int x, int z, int from, int to) {
            CutTrees.Cut cut = new CutTrees.Cut();
            for (int y = from; y <= to; y++) {
                BlockPos p = new BlockPos(x, y, z);
                if (blocks.containsKey(p)) {
                    cut.add(p, at(x, y, z), null);
                }
                blocks.remove(p);
            }
            return cut;
        }

        int count(IBlockState state) {
            return (int) blocks.values().stream().filter(s -> s == state).count();
        }
    }

    @Test
    void theClearStepRecordsLogsHugeMushroomBlocksAndLeavesOnly() {
        CutTrees.Cut cut = new CutTrees.Cut();
        cut.add(new BlockPos(0, 1, 0), LOG, null);
        cut.add(new BlockPos(0, 2, 0), Blocks.RED_MUSHROOM_BLOCK.getDefaultState(), null);
        cut.add(new BlockPos(0, 3, 0), LEAF, null);
        cut.add(new BlockPos(0, 4, 0), PLAYER_LEAF, null);
        cut.add(new BlockPos(0, 5, 0), BRICK, null);
        cut.add(new BlockPos(0, 6, 0), DIRT, null);
        assertEquals(2, cut.wood.size());
        assertEquals(2, cut.leaves.size(), "a leaf a player placed is still a leaf the cut went through");
        assertFalse(cut.isEmpty());
        assertTrue(new CutTrees.Cut().isEmpty());
    }

    @Test
    void theTopOfACutTreeAndItsLeavesAreRemoved() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(LOG, w.at(0, 1, 0), "the stump below the clear space stands on ground and stays");
        for (int y = 5; y <= 9; y++) {
            assertEquals(AIR, w.at(0, y, 0), "the trunk above the cut is removed at y " + y);
        }
        assertEquals(0, w.count(LEAF), "no leaf is kept by a log any more");
        assertEquals(5, r.wood);
        assertEquals(4 * 25 - 3, r.leaves);
        assertEquals(0, r.groupsAtEdge);
        assertFalse(r.stopped);
    }

    @Test
    void aTrunkInTheClosedRockOfACryptStaysWhereverItIsCut() {
        VolumeSet rock = VolumeSet.of(Box.between(-3, 1, -3, 3, 8, 3));
        for (boolean closed : new boolean[] {true, false}) {
            // Cut inside the rock, right below it and right above it: at its lowest, a middle and its highest block in turn.
            for (int cut : new int[] {1, 2, 5, 8, 9}) {
                World w = new World(1000);
                w.region = new CutTrees.Region(Box.between(-1000, 0, -1000, 1000, 255, 1000), VolumeSet.empty(), closed ? rock : VolumeSet.empty());
                for (int y = 1; y <= 12; y++) {
                    w.put(0, y, 0, LOG);
                }
                CutTrees.remove(w, w.clear(0, 0, cut, cut));
                for (int y = 1; y <= 8; y++) {
                    boolean stays = y != cut && closed;
                    assertEquals(stays ? LOG : AIR, w.at(0, y, 0), "log at " + y + ", cut at " + cut + ", closed " + closed);
                }
                assertEquals(closed && cut < 8 ? LOG : AIR, w.at(0, 12, 0), "the top hangs on the logs in the rock, cut at " + cut);
            }
            // A thick tree beside the rock, cut outside it.
            World w = new World(1000);
            w.region = new CutTrees.Region(Box.between(-1000, 0, -1000, 1000, 255, 1000), VolumeSet.empty(), closed ? rock : VolumeSet.empty());
            for (int y = 4; y <= 8; y++) {
                w.put(3, y, 0, LOG);
                w.put(4, y, 0, LOG);
            }
            CutTrees.remove(w, w.clear(4, 0, 4, 6));
            assertEquals(closed ? 7 : 0, w.count(LOG), "closed " + closed);
        }
    }

    @Test
    void theCutTopBesideAStandingTreeGoesAndTheStandingTreeKeepsItsLeaves() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // Its leaves touch the cut tree's leaves at x 2; no log joins the two trees.
        w.tree(4, 0, 9, LEAF);
        Map<BlockPos, IBlockState> before = new HashMap<>(w.blocks);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(5, r.wood, "the cut top is removed");
        assertEquals(AIR, w.at(0, 9, 0));
        for (int y = 1; y <= 9; y++) {
            assertEquals(LOG, w.at(4, y, 0), "the standing trunk stays at y " + y);
        }
        assertEquals(1, r.groupsStanding, "the stump is the one group next to the cut left standing");
        for (Map.Entry<BlockPos, IBlockState> e : before.entrySet()) {
            BlockPos p = e.getKey();
            // Its leaves at y 7 to 9 are 4 or fewer steps from its trunk; the corners of its top layer are 5, as the game makes them.
            if (e.getValue() == LEAF && p.getX() >= 2 && p.getY() <= 9) {
                assertEquals(LEAF, w.at(p.getX(), p.getY(), p.getZ()), "a leaf of the standing tree stays at " + p);
            }
        }
        assertEquals(AIR, w.at(-2, 8, 0), "a leaf of the cut tree far from the standing one is removed");
        assertEquals(AIR, w.at(-1, 9, -2));
        // Over the standing trunk's top every path to a log takes a step up.
        assertEquals(LEAF, w.at(4, 10, 0), "the leaf on the standing trunk's top stays");
        assertEquals(LEAF, w.at(3, 10, 1));
        assertEquals(LEAF, w.at(5, 10, -1));
    }

    @Test
    void aLeafMoreThanFourBlocksFromTheCutAndTheRemovedGroupsIsNotJudged() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // A standing tree whose leaves do not touch the cut tree's; the corners of its top layer are 5 steps from its trunk.
        w.tree(7, 0, 9, LEAF);
        CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(AIR, w.at(2, 10, 2), "the cut tree's leaves go");
        // Held by no log, but 5 or more blocks from every block the clear space or the group step removed: not judged,
        // though it is 3 blocks from leaves the leaf step removed. A natural corner leaf like it stays in the game too.
        assertEquals(LEAF, w.at(5, 10, 2), "a corner 5 blocks from the cut trunk stays as the game left it");
        assertEquals(LEAF, w.at(5, 10, -2));
        assertEquals(LEAF, w.at(9, 10, 2));
        assertEquals(LEAF, w.at(9, 10, -2));
        assertEquals(LOG, w.at(7, 9, 0));
    }

    @Test
    void aPreserveSpaceKeepsTheTreePartInsideIt() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        Box preserve = Box.between(-2, 9, -2, 2, 10, 2);
        w.preserve(preserve);
        Map<BlockPos, IBlockState> before = new HashMap<>(w.blocks);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(0, w.writesOutside, "nothing is written inside the preserve space");
        for (Map.Entry<BlockPos, IBlockState> e : before.entrySet()) {
            BlockPos p = e.getKey();
            if (preserve.contains(p.getX(), p.getY(), p.getZ())) {
                assertEquals(e.getValue(), w.at(p.getX(), p.getY(), p.getZ()), "the block in the preserve space stays at " + p);
            }
        }
        assertEquals(4, r.wood, "the cut logs below the preserve space go");
        assertEquals(AIR, w.at(0, 8, 0));
        assertEquals(1, r.groupsAtEdge, "the group reaches into the preserve space, where its top stays");
        assertEquals(LEAF.withProperty(BlockLeaves.CHECK_DECAY, true), w.at(-2, 8, 0),
                "a leaf below the preserve space, which may hold it, stays with the game's decay check");
    }

    @Test
    void aGroupOverABlockThatCannotBeReadStays() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // A branch of the cut top lies over a preserve space; what the space holds may carry it, so the top stays.
        w.put(1, 5, 0, LOG);
        w.preserve(Box.between(1, 4, 0, 1, 4, 0));
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(0, r.wood);
        assertEquals(2, r.groupsStanding, "the stump and the top over the preserve space");
        assertEquals(LOG, w.at(0, 9, 0));
        assertEquals(LOG, w.at(1, 5, 0));
        assertEquals(LEAF, w.at(-2, 8, 0), "the top's logs still hold its leaves");
    }

    @Test
    void aSnowLayerOnASnowLayerThatGoesGoesToo() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        w.put(0, 11, 0, SNOW.withProperty(BlockSnow.LAYERS, 8));
        w.put(0, 12, 0, SNOW);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(AIR, w.at(0, 11, 0), "the snow on the removed leaf goes");
        assertEquals(AIR, w.at(0, 12, 0), "the snow that lay on that snow goes too");
        assertEquals(2, r.attached);
    }

    @Test
    void aBranchJoinedToAStandingTreeKeepsTheCutTop() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        w.tree(4, 0, 9, LEAF);
        w.put(1, 8, 1, LOG);
        w.put(2, 8, 1, LOG);
        w.put(3, 8, 1, LOG);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(0, r.wood, "the top rests on the standing tree through the branch");
        assertEquals(LOG, w.at(0, 9, 0));
        assertEquals(LOG, w.at(1, 8, 1));
        assertEquals(LEAF, w.at(-2, 8, 0), "a leaf within 4 of the top's logs stays");
    }

    @Test
    void aLeafFourStepsFromALogStaysAndFiveStepsGoes() {
        World w = new World(1000);
        w.put(0, 0, 0, DIRT);
        for (int y = 1; y <= 5; y++) {
            w.put(0, y, 0, LOG);
        }
        for (int x = 1; x <= 6; x++) {
            w.put(x, 5, 0, LEAF);
        }
        // The clear space removed a leaf above the row; no log was cut.
        w.put(3, 6, 0, LEAF);
        CutTrees.Result r = CutTrees.remove(w, w.clear(3, 0, 6, 6));
        assertEquals(LEAF, w.at(4, 5, 0), "4 steps through leaves from the log");
        assertEquals(AIR, w.at(5, 5, 0), "5 steps");
        assertEquals(AIR, w.at(6, 5, 0));
        assertEquals(2, r.leaves);
        assertEquals(0, r.wood);
    }

    @Test
    void aLeafReachesALogOnlyThroughLeaves() {
        World w = new World(1000);
        w.put(0, 0, 0, DIRT);
        for (int y = 1; y <= 5; y++) {
            w.put(0, y, 0, LOG);
        }
        // Air at x 1: the game's leaf decay does not look through it.
        w.put(2, 5, 0, LEAF);
        w.put(2, 6, 0, LEAF);
        CutTrees.remove(w, w.clear(2, 0, 6, 6));
        assertEquals(AIR, w.at(2, 5, 0));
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
        // Blocks that are no tree, on and beside removed trunk blocks: the step looks at both places. A template's own
        // blocks are not in the world yet when the step runs: the builders write them after it.
        w.put(0, 10, 0, BRICK);
        w.put(1, 5, 0, BRICK);
        Map<BlockPos, IBlockState> before = new HashMap<>(w.blocks);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(0, w.writesOutside, "nothing is written outside the columns");
        assertEquals(LOG, w.at(3, 8, 0), "the part of the branch outside the columns stays");
        assertEquals(LOG, w.at(4, 8, 0));
        assertEquals(AIR, w.at(2, 8, 0), "the part inside, which stands on nothing, is removed");
        assertEquals(1, r.groupsAtEdge);
        assertEquals(AIR, w.at(0, 9, 0), "the trunk under the brick is removed");
        assertEquals(BRICK, w.at(0, 10, 0), "a block that is no tree, on a removed log, stays");
        assertEquals(BRICK, w.at(1, 5, 0), "a block that is no tree, beside a removed log, stays");
        int playerLeaves = 0;
        for (Map.Entry<BlockPos, IBlockState> e : before.entrySet()) {
            BlockPos p = e.getKey();
            if (e.getValue() == PLAYER_LEAF) {
                playerLeaves++;
                assertEquals(PLAYER_LEAF, w.at(p.getX(), p.getY(), p.getZ()), "a leaf that does not decay stays as it was at " + p);
            }
        }
        assertTrue(playerLeaves > 50);
    }

    @Test
    void aLeafNextToBlocksThatCannotBeReadStaysWithTheDecayCheck() {
        World w = new World(2);
        w.tree(0, 0, 9, LEAF);
        IBlockState checked = LEAF.withProperty(BlockLeaves.CHECK_DECAY, true);
        w.put(2, 9, 0, checked);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(checked, w.at(2, 8, 0), "a log may lie past the columns, so a leaf at their edge stays, for the game's leaf decay");
        assertEquals(checked, w.at(2, 9, 0), "a leaf that has the check already keeps it");
        assertNull(w.get(3, 8, 0));
        assertEquals(AIR, w.at(-2, 8, 0), "a leaf with no log within reach is removed");
        // Leaves within 4 steps through leaves of the unreadable column x 3 stay with the check: x -1 to 2 of the tree's
        // leaves, 19 in each of the layers y 7 to 9 (the trunk stood in the middle) and 20 at y 10, less the leaf at x -1, z 0
        // of each of those three layers, which the removed trunk puts 5 steps away; one had the check already.
        assertEquals(3 * 18 + 20 - 1, r.leavesMarked);
        assertEquals(3 * 18 + 20, w.count(checked));
        assertEquals(AIR, w.at(-1, 8, 0), "behind the removed trunk a leaf is 5 steps from the unreadable blocks");
    }

    @Test
    void whatLayOnOrHungFromARemovedTreeBlockGoes() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // Snow on a top leaf that goes, and snow beside it on a brick that stays.
        w.put(1, 11, 0, SNOW);
        w.put(3, 9, 0, BRICK);
        w.put(3, 10, 0, SNOW);
        // Vines on the trunk's north face, from the stump up; the lower ones hang on the vine above too.
        for (int y = 1; y <= 6; y++) {
            w.put(0, y, -1, VINE_ON_SOUTH);
        }
        // A cocoa pod on the trunk's east face, above the cut.
        IBlockState cocoa = Blocks.COCOA.getDefaultState().withProperty(BlockHorizontal.FACING, EnumFacing.WEST);
        w.put(1, 6, 0, cocoa);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(AIR, w.at(1, 11, 0), "the snow on a removed leaf goes");
        assertEquals(SNOW, w.at(3, 10, 0), "the snow on the brick stays");
        for (int y = 2; y <= 6; y++) {
            assertEquals(AIR, w.at(0, y, -1), "a vine whose log is gone goes, at y " + y);
        }
        assertEquals(VINE_ON_SOUTH, w.at(0, 1, -1), "the vine on the stump stays");
        assertEquals(AIR, w.at(1, 6, 0), "the cocoa pod on a removed log goes");
        assertEquals(1 + 5 + 1, r.attached);
    }

    @Test
    void aVineKeepsTheSidesThatStillHaveSupport() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        w.put(-1, 6, -1, BRICK);
        // On the trunk to the south and on the brick to the west.
        IBlockState twoSides = VINE_ON_SOUTH.withProperty(BlockVine.WEST, true);
        w.put(0, 6, -1, twoSides);
        CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(twoSides.withProperty(BlockVine.SOUTH, false), w.at(0, 6, -1));
    }

    @Test
    void aVineHangingFromAVineThatStaysStays() {
        World w = new World(1000);
        w.put(0, 0, 0, DIRT);
        for (int y = 1; y <= 4; y++) {
            w.put(0, y, 0, LOG);
        }
        // A brick on the stump holds the top vine; the two vines below it hang from it.
        w.put(0, 5, 0, BRICK);
        for (int y = 3; y <= 5; y++) {
            w.put(0, y, -1, VINE_ON_SOUTH);
        }
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        for (int y = 3; y <= 5; y++) {
            assertEquals(VINE_ON_SOUTH, w.at(0, y, -1), "a vine hanging from the vine above stays, at y " + y);
        }
        assertEquals(0, r.attached);
    }

    @Test
    void aVineWithNoSideGoesWithTheBlockAboveIt() {
        World w = new World(1000);
        w.tree(0, 0, 9, LEAF);
        // As the game saves it: a vine under a leaf, with no side.
        IBlockState hanging = Blocks.VINE.getDefaultState();
        w.put(1, 6, 0, hanging);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(AIR, w.at(1, 6, 0), "the vine under a removed leaf goes");
        assertEquals(1, r.attached);
    }

    /** A stalagnate of BetterNether grows from the floor to the ceiling: what stands on the floor stays, what hangs from the ceiling goes. */
    @Test
    void whatACutLeavesOfAPlantOfBetterNetherIsRemoved() {
        World w = new World(1000);
        IBlockState plant = new net.minecraft.block.Block(net.minecraft.block.material.Material.WOOD).setRegistryName("betternether", "stalagnate_middle").getDefaultState();
        w.put(0, 0, 0, DIRT);
        for (int y = 1; y <= 9; y++) {
            w.put(0, y, 0, plant);
        }
        w.put(0, 10, 0, DIRT);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 4, 6));
        assertEquals(plant, w.at(0, 3, 0), "it stands on ground");
        for (int y = 7; y <= 9; y++) {
            assertEquals(AIR, w.at(0, y, 0), "loose at " + y);
        }
        assertEquals(3, r.wood);
        assertEquals(DIRT, w.at(0, 10, 0));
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
        assertEquals(AIR, w.at(1, 7, 1), "the cap is removed");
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
        // A leaf no log holds, near the cut log.
        w.put(-3, 2, 0, LEAF);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 2, 2));
        assertTrue(r.stopped);
        assertEquals(0, r.wood);
        assertEquals(LOG, w.at(10, 10, 10));
        assertEquals(AIR, w.at(-3, 2, 0), "past the bound the leaves near what was removed are still judged");
        assertEquals(1, r.leaves);
    }

    @Test
    void aGroupAsLargeAsTheBoundIsRemoved() {
        World w = new World(1000);
        w.put(0, 0, 0, DIRT);
        w.put(0, 1, 0, LOG);
        w.put(0, 2, 0, LOG);
        // A floating block of exactly as many logs as the search may look at, joined to the cut trunk.
        int side = 32;
        assertEquals(CutTrees.MOST_BLOCKS, side * side * side);
        for (int x = 0; x < side; x++) {
            for (int y = 3; y < 3 + side; y++) {
                for (int z = 0; z < side; z++) {
                    w.put(x, y, z, LOG);
                }
            }
        }
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 1, 2));
        assertFalse(r.stopped);
        assertEquals(AIR, w.at(side - 1, 2 + side, side - 1), "the whole group goes");
        assertEquals(0, w.count(LOG));
    }

    @Test
    void theGroupsRemovedBeforeTheBoundStillHaveTheirLeavesAndSnowJudged() {
        World w = new World(1000);
        // A small tree whose top the cut leaves floating; the clear step meets it first.
        w.put(-10, 0, 0, DIRT);
        for (int y = 1; y <= 10; y++) {
            w.put(-10, y, 0, LOG);
        }
        // A leaf near the top only, more than 4 blocks from the cut, and snow on the top.
        w.put(-12, 10, 0, LEAF);
        w.put(-10, 11, 0, SNOW);
        // Then a floating block of logs larger than the bound.
        w.put(0, 0, 0, DIRT);
        w.put(0, 1, 0, LOG);
        w.put(0, 2, 0, LOG);
        int side = 33;
        for (int x = 0; x < side; x++) {
            for (int y = 3; y < 3 + side; y++) {
                for (int z = 0; z < side; z++) {
                    w.put(x, y, z, LOG);
                }
            }
        }
        CutTrees.Cut cut = w.clear(-10, 0, 2, 2);
        cut.wood.addAll(w.clear(0, 0, 1, 2).wood);
        CutTrees.Result r = CutTrees.remove(w, cut);
        assertTrue(r.stopped);
        assertEquals(AIR, w.at(-10, 10, 0), "the small top was removed before the bound");
        assertEquals(LOG, w.at(10, 10, 10), "the large group stays");
        assertEquals(AIR, w.at(-12, 10, 0), "a leaf near a group removed before the bound is still judged");
        assertEquals(AIR, w.at(-10, 11, 0), "snow on a group removed before the bound still goes");
    }

    @Test
    void aVineBesideOrUnderBlocksThatCannotBeReadStays() {
        // The columns end at x 1.
        World w = new World(1);
        w.tree(0, 0, 9, LEAF);
        // On the trunk to the west and on an unread block to the east: it loses only the west side.
        IBlockState twoSides = Blocks.VINE.getDefaultState().withProperty(BlockVine.WEST, true).withProperty(BlockVine.EAST, true);
        w.put(1, 6, 0, twoSides);
        // On the trunk to the south, under a preserve space: what the space holds may carry it.
        w.put(0, 6, -1, VINE_ON_SOUTH);
        w.preserve(Box.between(0, 7, -1, 0, 7, -1));
        CutTrees.remove(w, w.clear(0, 0, 2, 4));
        assertEquals(AIR, w.at(0, 9, 0), "the cut top goes");
        assertEquals(twoSides.withProperty(BlockVine.WEST, false), w.at(1, 6, 0));
        assertEquals(VINE_ON_SOUTH, w.at(0, 6, -1));
    }

    @Test
    void theRegionEndsAtTheWorldsHeight() {
        CutTrees.Region region = new CutTrees.Region(Box.between(0, 10, 0, 4, 20, 4), VolumeSet.empty(), VolumeSet.empty());
        assertTrue(region.contains(2, 0, 2), "the columns run the world's whole height");
        assertTrue(region.contains(2, 255, 2));
        assertFalse(region.contains(2, -1, 2));
        assertFalse(region.contains(2, 256, 2));
        assertFalse(region.contains(5, 15, 2));
        assertFalse(region.contains(-1, 15, 2));
        assertFalse(region.contains(2, 15, -1));
        assertFalse(region.contains(2, 15, 5));
        assertTrue(region.contains(0, 15, 0));
        assertTrue(region.contains(4, 15, 4));
    }

    @Test
    void aLeafFourBlocksFromTheCutIsJudgedByEveryLogThatCanHoldIt() {
        World w = new World(1000);
        // A standing trunk 8 blocks from the cut, with a row of leaves reaching to 4 blocks from it.
        w.put(8, 0, 0, DIRT);
        for (int y = 1; y <= 5; y++) {
            w.put(8, y, 0, LOG);
        }
        for (int x = 4; x <= 7; x++) {
            w.put(x, 5, 0, LEAF);
        }
        // Loose leaves exactly 4 blocks from the one block the clear space removed, along z, x and y.
        w.put(0, 5, 4, LEAF);
        w.put(-4, 5, 0, LEAF);
        w.put(0, 9, 0, LEAF);
        w.put(0, 5, 0, LEAF);
        CutTrees.Result r = CutTrees.remove(w, w.clear(0, 0, 5, 5));
        assertEquals(LEAF, w.at(4, 5, 0), "4 steps through leaves from a log 8 blocks from the cut: it stays");
        assertEquals(AIR, w.at(0, 5, 4), "a leaf no log holds, 4 blocks from the cut, goes");
        assertEquals(AIR, w.at(-4, 5, 0));
        assertEquals(AIR, w.at(0, 9, 0));
        assertEquals(3, r.leaves);
    }
}
