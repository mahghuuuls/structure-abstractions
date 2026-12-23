package com.mahghuuuls.structureabstractions.generation;

import java.util.Map;

import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/** Sends changed chunk sections, with their light and tile entities, to the players who have the chunk already. */
final class ChunkSender {

    /** A packet with all sections replaces the client's whole chunk, and the entities in it get lost there; so the halves go one by one. */
    private static final int LOWER = 0x00FF;
    private static final int UPPER = 0xFF00;

    private ChunkSender() {
    }

    /** @param sections the chunks by {@link ChunkPos#asLong}, each with a bit for every section to send */
    static void send(World world, Map<Long, Integer> sections) {
        if (!(world instanceof WorldServer)) {
            return;
        }
        sections.forEach((key, mask) -> {
            PlayerChunkMapEntry seen = ((WorldServer) world).getPlayerChunkMap().getEntry((int) (long) key, (int) (key >> 32));
            Chunk chunk = seen == null || !seen.isSentToPlayers() ? null : seen.getChunk();
            if (chunk == null) {
                return;
            }
            for (int half : new int[] {mask & LOWER, mask & UPPER}) {
                if (half != 0) {
                    seen.sendPacket(new SPacketChunkData(chunk, half));
                }
            }
        });
    }
}
