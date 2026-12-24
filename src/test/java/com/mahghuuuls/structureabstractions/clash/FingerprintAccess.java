package com.mahghuuuls.structureabstractions.clash;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;
import net.minecraft.block.state.IBlockState;

/** Lets tests in other packages ask the damage watch about a build. */
public final class FingerprintAccess {

    /** The blocks of a world, by position. */
    public interface World {
        IBlockState at(int x, int y, int z);
    }

    private FingerprintAccess() {
    }

    /** How many columns the watch reports when a world changes from one state to the other. */
    public static int clashes(ChunkBlocks.Source built, World finished, World later) {
        ClashRecord record = ColumnFingerprints.take(built, (cx, cz) -> finished::at);
        return ColumnFingerprints.compare(record, built, (cx, cz) -> later::at).clashes;
    }
}
