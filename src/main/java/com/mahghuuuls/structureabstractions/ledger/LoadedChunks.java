package com.mahghuuuls.structureabstractions.ledger;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/**
 * Reads chunks that are loaded, without loading one and without cancelling a queued unload: the
 * game's own chunk getters keep a chunk that is about to unload loaded, so a check that reads a
 * chunk far from every player through them would keep it in memory.
 */
public final class LoadedChunks {

    private LoadedChunks() {
    }

    /** The loaded chunk, or null when it is not loaded. */
    @Nullable
    public static Chunk get(World world, int chunkX, int chunkZ) {
        if (!(world instanceof WorldServer)) {
            return world == null ? null : world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        }
        // The server's own answer to that question also takes the chunk off the list of those to unload.
        return ((WorldServer) world).getChunkProvider().loadedChunks.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    /** True when the chunk is loaded and populated. */
    public static boolean populated(World world, int chunkX, int chunkZ) {
        Chunk chunk = get(world, chunkX, chunkZ);
        return chunk != null && chunk.isTerrainPopulated();
    }

    /**
     * True when the chunk is loaded or saved: the game answers from its loaded chunks and the
     * region file's chunk table, without loading the chunk.
     */
    public static boolean saved(World world, int chunkX, int chunkZ) {
        return world instanceof WorldServer && ((WorldServer) world).getChunkProvider().isChunkGeneratedAt(chunkX, chunkZ);
    }

    /** The block at a position in a loaded chunk, or null when its chunk is not loaded. */
    @Nullable
    public static IBlockState state(World world, BlockPos pos) {
        Chunk chunk = get(world, pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }
}
