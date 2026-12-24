package com.mahghuuuls.structureabstractions.integration;

import java.util.Collections;

import javax.annotation.Nullable;

import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureComponent;
import net.minecraft.world.gen.structure.StructureStart;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * A structure of another mod that is laid out in the game's own pieces and then built in one
 * step, without a record in the world. For adapters whose hook sits at that step.
 */
public final class PieceStructures {

    /** What a piece may change past its own box: neighbors that are told, and what falls or flows there, as the lava of the Nether. */
    private static final int BESIDE = 8;
    private static final int BELOW = 2;

    private PieceStructures() {
    }

    /**
     * The question about one laid out structure: the box around all its pieces, under its kind, the
     * chunk it starts in and that box. The layout is drawn anew each time, so one that is laid out again in the
     * same chunk, after a crash that lost the chunk, must be decided again. Null when it has no piece, because then it writes nothing.
     */
    @Nullable
    public static AdapterHook.Request request(String kind, StructureStart start) {
        StructureBoundingBox all = null;
        for (StructureComponent piece : start.getComponents()) {
            StructureBoundingBox b = piece.getBoundingBox();
            if (all == null) {
                all = new StructureBoundingBox(b);
            } else {
                all.expandTo(b);
            }
        }
        if (all == null) {
            return null;
        }
        Box around = around(all);
        return new AdapterHook.Request(key(kind, start.getChunkPosX(), start.getChunkPosZ(), around), around, Collections.<Box>emptyList());
    }

    /** Up to the top of the world: some hang chains from the ceiling, however high it is. */
    static Box around(StructureBoundingBox b) {
        return Box.between(b.minX - BESIDE, Math.max(0, b.minY - BELOW), b.minZ - BESIDE,
                b.maxX + BESIDE, 255, b.maxZ + BESIDE);
    }

    static String key(String kind, int chunkX, int chunkZ, Box around) {
        return kind + "@" + chunkX + "," + chunkZ + " " + around;
    }
}
