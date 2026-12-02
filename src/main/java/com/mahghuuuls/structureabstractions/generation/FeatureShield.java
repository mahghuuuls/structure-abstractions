package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.world.World;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Keeps the game's water and lava lakes and its water and lava springs away from an unfinished
 * placement built in parts: a chunk's lake or spring is denied when its reach meets the space of
 * such a placement, so a later part is not left on a lake the plan could not see. A chunk's lakes
 * and springs start inside its population area and reach at most 16 blocks further; the reach
 * counted is the population area grown by 16 blocks on every side, at every height. The shield
 * asks the ledger only, loads nothing and holds no state. Generators that do not post the Forge
 * events are not covered.
 */
public final class FeatureShield {

    /** How far a lake or spring reaches from the population area it starts in, in blocks. */
    static final int REACH = 16;

    private final GenerationStats stats;

    public FeatureShield(GenerationStats stats) {
        this.stats = stats;
    }

    @SubscribeEvent
    public void onPopulate(PopulateChunkEvent.Populate event) {
        PopulateChunkEvent.Populate.EventType type = event.getType();
        if ((type == PopulateChunkEvent.Populate.EventType.LAKE || type == PopulateChunkEvent.Populate.EventType.LAVA)
                && shielded(event.getWorld(), event.getChunkX(), event.getChunkZ())) {
            event.setResult(Event.Result.DENY);
            stats.featureDenied();
        }
    }

    @SubscribeEvent
    public void onDecorate(DecorateBiomeEvent.Decorate event) {
        DecorateBiomeEvent.Decorate.EventType type = event.getType();
        if ((type == DecorateBiomeEvent.Decorate.EventType.LAKE_WATER || type == DecorateBiomeEvent.Decorate.EventType.LAKE_LAVA)
                && shielded(event.getWorld(), event.getChunkPos().x, event.getChunkPos().z)) {
            event.setResult(Event.Result.DENY);
            stats.featureDenied();
        }
    }

    /** True when the reach of the chunk's lakes and springs meets an unfinished placement built in parts. */
    static boolean shielded(World world, int chunkX, int chunkZ) {
        if (world.isRemote) {
            return false;
        }
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return false;
        }
        int minX = Box.populationAreaMin(chunkX) - REACH;
        int minZ = Box.populationAreaMin(chunkZ) - REACH;
        int size = Box.POPULATION_AREA_SIZE + 2 * REACH;
        Box reach = Box.between(minX, 0, minZ, minX + size - 1, world.getHeight() - 1, minZ + size - 1);
        for (Placement p : ledger.holdingIn(reach)) {
            if (p.builtInParts() && (p.state() == PlacementState.APPROVED || p.state() == PlacementState.UNDER_CONSTRUCTION)) {
                return true;
            }
        }
        return false;
    }
}
