package com.mahghuuuls.structureabstractions.integration.rexs;

import java.util.Collections;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterRegistry;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.template.PlacementSettings;
import net.minecraft.world.gen.structure.template.Template;

/** What the Rex's Mixin calls. The Mixin only forwards; the translation to the gate is here. */
public final class RexsHooks {

    private RexsHooks() {
    }

    /**
     * Called just before Rex's places a structure's template, which is before its first block
     * write. Returns true when the structure must not generate. Rex's has no known entrances, so
     * its whole perimeter is treated as one: the external margin keeps library placements away
     * on every side. Any error turns the adapter off and lets Rex's continue unchanged.
     */
    public static boolean cancelBeforePlacement(World world, BlockPos position, Template template, PlacementSettings settings,
                                                String structureName) {
        if (world.isRemote || !AdapterRegistry.active(RexsAdapter.ID)) {
            return false;
        }
        try {
            AdapterRegistry.checkDeveloperFailure(RexsAdapter.ID);
            ExternalStructureGate gate = ExternalStructureGate.of(world);
            if (gate == null) {
                // The placement records cannot be read: the library approves nothing here, so it has nothing to protect.
                return false;
            }
            BlockPos size = template.getSize();
            Box envelope = RexsEnvelope.of(position.getX(), position.getY(), position.getZ(), size.getX(), size.getY(), size.getZ(),
                    quarterTurns(settings.getRotation()));
            String key = structureName + "@" + position.getX() + "," + position.getY() + "," + position.getZ();
            ExternalStructureGate.Result result = gate.decide(RexsAdapter.ID, key, envelope, Collections.emptyList());
            AdapterRegistry.decided(RexsAdapter.ID, key, result);
            return result.decision == ExternalStructureGate.Decision.CANCEL;
        } catch (RuntimeException | LinkageError e) {
            AdapterRegistry.failed(RexsAdapter.ID, "structure " + structureName + " at " + position.getX() + " " + position.getY() + " " + position.getZ(), e);
            return false;
        }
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
