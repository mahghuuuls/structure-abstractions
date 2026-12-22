package com.mahghuuuls.structureabstractions.clash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.math.BlockPos;

/** The fingerprint of a placement of several chunks, on both sides of 0. */
class ColumnFingerprintsTest {

    private static final Box COLUMNS = Box.between(-20, 0, -5, 37, 0, 30);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private final Map<BlockPos, IBlockState> placed = new HashMap<>();
    private final Map<BlockPos, IBlockState> world = new HashMap<>();
    private final Set<Long> notLoaded = new HashSet<>();

    private final ChunkBlocks.Source source = new ChunkBlocks.Source() {
        @Override
        public Box columns() {
            return COLUMNS;
        }

        @Override
        public ChunkBlocks in(int chunkX, int chunkZ) {
            ChunkBlocks out = new ChunkBlocks(chunkX, chunkZ);
            placed.forEach((at, state) -> {
                if (at.getX() >> 4 == chunkX && at.getZ() >> 4 == chunkZ) {
                    out.put(at.getX(), at.getY(), at.getZ(), state);
                }
            });
            return out;
        }
    };

    private final ColumnFingerprints.Chunks chunks = (cx, cz) -> notLoaded.contains((long) cx << 32 | cz & 0xFFFFFFFFL) ? null
            : (x, y, z) -> world.getOrDefault(new BlockPos(x, y, z), Blocks.AIR.getDefaultState());

    /** A floor of stone with a wall of planks on every third row, up to the top of the world. */
    private void build() {
        for (int x = COLUMNS.minX(); x <= COLUMNS.maxX(); x++) {
            for (int z = COLUMNS.minZ(); z <= COLUMNS.maxZ(); z++) {
                placed.put(new BlockPos(x, 60, z), Blocks.STONE.getDefaultState());
                if (z % 3 == 0) {
                    placed.put(new BlockPos(x, 61, z), Blocks.PLANKS.getDefaultState());
                    placed.put(new BlockPos(x, 255, z), Blocks.LEAVES.getDefaultState());
                }
            }
        }
        world.putAll(placed);
    }

    private ColumnFingerprints.Changes compare(ClashRecord record) {
        return ColumnFingerprints.compare(record, source, chunks);
    }

    private static int column(ClashRecord record, int x, int z) {
        for (int i = 0; i < record.columnCount(); i++) {
            if (record.columnX(i) == x && record.columnZ(i) == z) {
                return i;
            }
        }
        throw new AssertionError("column " + x + "," + z + " is not watched");
    }

    @Test
    void everyColumnIsWatchedAndEachChangeIsFoundOnceInItsColumn() {
        build();
        ClashRecord record = ColumnFingerprints.take(source, chunks);
        assertEquals(COLUMNS.sizeX() * COLUMNS.sizeZ(), record.columnCount());
        assertEquals(0, record.excludedCount());
        ColumnFingerprints.Changes none = compare(record);
        assertEquals(0, none.clashes + none.natural);

        List<BlockPos> cells = new ArrayList<>(placed.keySet());
        Random random = new Random(48);
        for (int round = 0; round < 200; round++) {
            BlockPos at = cells.get(random.nextInt(cells.size()));
            IBlockState was = world.put(at, Blocks.GOLD_BLOCK.getDefaultState());
            ColumnFingerprints.Changes changes = compare(record);
            boolean leaves = was.getBlock() == Blocks.LEAVES;
            assertEquals(leaves ? 0 : 1, changes.clashes, at + " was " + was);
            assertEquals(leaves ? 1 : 0, changes.natural, at + " was " + was);
            if (!leaves) {
                assertEquals(column(record, at.getX(), at.getZ()), changes.firstClash);
            }
            world.put(at, was);
        }
        // A block beside the placed ones is not the structure's.
        world.put(new BlockPos(0, 62, 0), Blocks.GOLD_BLOCK.getDefaultState());
        assertEquals(0, compare(record).clashes);
    }

    @Test
    void theFirstChangeIsTheFirstInTheRecordWhateverItsChunk() {
        build();
        ClashRecord record = ColumnFingerprints.take(source, chunks);
        for (int[] at : new int[][] {{30, 20}, {-20, 30}, {-3, -5}}) {
            world.put(new BlockPos(at[0], 60, at[1]), Blocks.AIR.getDefaultState());
        }
        ColumnFingerprints.Changes changes = compare(record);
        assertEquals(3, changes.clashes);
        assertEquals(-20, record.columnX(changes.firstClash));
        assertEquals(30, record.columnZ(changes.firstClash));
        for (int i = 1; i < record.columnCount(); i++) {
            assertTrue(record.columnX(i) >= record.columnX(i - 1), "the columns are in the order of their x");
        }
    }

    @Test
    void whatIsAnotherBlockAlreadyIsLeftOut() {
        build();
        world.put(new BlockPos(5, 61, 3), Blocks.CHEST.getDefaultState());
        // Every block of this column is another one: it is not watched, and nothing of it is noted.
        world.put(new BlockPos(6, 60, 4), Blocks.WATER.getDefaultState());
        ClashRecord record = ColumnFingerprints.take(source, chunks);
        assertEquals(COLUMNS.sizeX() * COLUMNS.sizeZ() - 1, record.columnCount());
        assertEquals(1, record.excludedCount());
        assertEquals("5,61,3", record.excluded(0, 0) + "," + record.excluded(0, 1) + "," + record.excluded(0, 2));
        world.put(new BlockPos(5, 61, 3), Blocks.AIR.getDefaultState());
        ColumnFingerprints.Changes changes = compare(record);
        assertEquals(0, changes.clashes + changes.natural);
        world.put(new BlockPos(5, 60, 3), Blocks.AIR.getDefaultState());
        assertEquals(1, compare(record).clashes, "the other blocks of its column are watched");
    }

    @Test
    void aChunkThatIsNotLoadedIsNeitherWatchedNorNoted() {
        build();
        notLoaded.add(1L << 32 | 0L);
        ClashRecord record = ColumnFingerprints.take(source, chunks);
        assertEquals(COLUMNS.sizeX() * COLUMNS.sizeZ() - 256, record.columnCount());
        assertEquals(0, record.excludedCount());
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                notLoaded.add((long) cx << 32 | cz & 0xFFFFFFFFL);
            }
        }
        assertNull(ColumnFingerprints.take(source, chunks));
    }
}
