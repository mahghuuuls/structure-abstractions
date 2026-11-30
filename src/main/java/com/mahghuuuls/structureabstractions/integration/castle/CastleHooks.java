package com.mahghuuuls.structureabstractions.integration.castle;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import java.util.Collections;
import net.minecraft.world.World;
import net.puffish.castle.ForgeWorldEditor;
import net.puffish.castle.builder.Coord;
import net.puffish.castle.builder.WorldEditor;
import net.puffish.castle.generator.Castle;
import net.puffish.castle.generator.CastleNode;
import net.puffish.castle.generator.Direction;

/** What the Castle Dungeons Mixin calls. The Mixin only forwards; the translation to the gate is here. */
public final class CastleHooks {

    private CastleHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(CastleAdapter.ID);
    }

    /**
     * Called when Castle Dungeons has laid out a castle and measured its ground, before its first
     * block write. Returns true when the castle must not be built. An editor that is not Castle
     * Dungeons' own world editor, or a castle without an entrance, is an error, which turns the
     * adapter off and lets Castle Dungeons continue unchanged.
     */
    public static boolean cancelCastle(WorldEditor editor, int chunkX, int chunkZ, Castle castle, Coord build, int thickness) {
        return AdapterHook.cancel(() -> worldOf(editor), CastleAdapter.ID,
                () -> "castle in chunk " + chunkX + " " + chunkZ + " at " + build.getX() + " " + build.getY() + " " + build.getZ(),
                () -> {
                    Box envelope = CastleEnvelope.of(build.getX(), build.getY(), build.getZ(), castle.getWidth(), castle.getHeight(),
                            castle.getLayers().size(), thickness);
                    return new AdapterHook.Request(CastleEnvelope.key(chunkX, chunkZ), envelope,
                            Collections.singletonList(entrance(castle, build)));
                });
    }

    private static World worldOf(WorldEditor editor) {
        if (!(editor instanceof ForgeWorldEditor)) {
            throw new IllegalStateException("Castle Dungeons used an unknown world editor: " + editor.getClass().getName());
        }
        return ((ForgeWorldEditor) editor).getWorld();
    }

    private static Box entrance(Castle castle, Coord build) {
        CastleNode[][] grid = castle.getLayers().get(0).getGrid();
        int width = castle.getWidth();
        int depth = castle.getHeight();
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) {
                CastleNode node = grid[i][j];
                if (!node.isEntrance()) {
                    continue;
                }
                Direction open = node.getConnections();
                CastleEnvelope.Side side = i == 0 && open.isNegativeX() ? CastleEnvelope.Side.WEST
                        : i == width - 1 && open.isPositiveX() ? CastleEnvelope.Side.EAST
                        : j == 0 && open.isNegativeY() ? CastleEnvelope.Side.NORTH
                        : j == depth - 1 && open.isPositiveY() ? CastleEnvelope.Side.SOUTH : null;
                if (side != null) {
                    return CastleEnvelope.entrance(build.getX(), build.getY(), build.getZ(), i, j, side);
                }
            }
        }
        throw new IllegalStateException("the castle has no entrance on its ground layer's edge");
    }
}
