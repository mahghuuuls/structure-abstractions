package com.mahghuuuls.structureabstractions.integration.rexs;

import java.util.Collections;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.template.PlacementSettings;
import net.minecraft.world.gen.structure.template.Template;

/** What the Rex's Mixin calls. The Mixin only forwards; the translation to the gate is here. */
public final class RexsHooks {

    private RexsHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(RexsAdapter.ID);
    }

    /**
     * Called just before Rex's places a structure's template, which is before its first block
     * write. Returns true when the structure must not generate. Rex's has no known entrances, so
     * its whole perimeter is treated as one: the external margin keeps library placements away
     * on every side. An empty template writes nothing, so it is neither decided nor recorded.
     */
    public static boolean cancelBeforePlacement(World world, BlockPos position, Template template, PlacementSettings settings,
                                                String structureName) {
        return AdapterHook.cancel(world, RexsAdapter.ID,
                () -> "structure " + structureName + " at " + position.getX() + " " + position.getY() + " " + position.getZ(),
                () -> {
                    BlockPos size = template.getSize();
                    Box envelope = RexsEnvelope.of(position.getX(), position.getY(), position.getZ(), size.getX(), size.getY(), size.getZ(),
                            quarterTurns(settings.getRotation()));
                    if (envelope == null) {
                        return null;
                    }
                    String key = structureName + "@" + position.getX() + "," + position.getY() + "," + position.getZ();
                    return new AdapterHook.Request(key, envelope, Collections.emptyList());
                });
    }

    private static int quarterTurns(Rotation rotation) {
        switch (rotation) {
            case CLOCKWISE_90:
                return 1;
            case CLOCKWISE_180:
                return 2;
            case COUNTERCLOCKWISE_90:
                return 3;
            default:
                return 0;
        }
    }
}
