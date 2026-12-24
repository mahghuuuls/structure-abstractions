package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.world.World;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Keeps the game's water and lava lakes and its water and lava springs away from a placement built
 * in parts, from its reservation on and while it holds its space: a chunk's lake or spring is
 * denied when its reach meets the space of such a placement, or for an underground placement its
 * space, shell or cover ({@link DecorationShield#guards}), so a later part is not left on a lake
 * the plan could not see, and a built part is not cut by a neighbour's lake. A chunk's lakes and
 * springs start inside its population area and reach at most 16 blocks further; the reach
 * counted is the population area grown by 16 blocks on every side, at every height. In a dimension
 * with a roof, as the Nether, the lava springs and the lava pockets hidden in its rock are denied
 * near every placement, one built in one step too. The other
 * features kept out of underground placements are {@link DecorationShield}'s. The shield asks
 * the ledger only, loads nothing and holds no state. Generators that do not post the Forge events
 * are not covered; one that posts them and does not heed the answer needs an adapter that asks
 * {@link #shielded(World, int, int)}.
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
        if (event.getResult() != Event.Result.DENY && liquid(type, WorldTerrain.roofed(event.getWorld()))
                && shielded(event.getWorld(), event.getChunkX(), event.getChunkZ())) {
            event.setResult(Event.Result.DENY);
            stats.featureDenied();
        }
    }

    @SubscribeEvent
    public void onDecorate(DecorateBiomeEvent.Decorate event) {
        DecorateBiomeEvent.Decorate.EventType type = event.getType();
        if (event.getResult() != Event.Result.DENY
                && (type == DecorateBiomeEvent.Decorate.EventType.LAKE_WATER || type == DecorateBiomeEvent.Decorate.EventType.LAKE_LAVA)
                && shielded(event.getWorld(), event.getChunkPos().x, event.getChunkPos().z)) {
            event.setResult(Event.Result.DENY);
            stats.featureDenied();
        }
    }

    /** True for the population features the shield denies: lakes, and below a roof the springs and hidden pockets of lava of the Nether. */
    static boolean liquid(PopulateChunkEvent.Populate.EventType type, boolean roofed) {
        return type == PopulateChunkEvent.Populate.EventType.LAKE || type == PopulateChunkEvent.Populate.EventType.LAVA
                || (roofed && (type == PopulateChunkEvent.Populate.EventType.NETHER_LAVA || type == PopulateChunkEvent.Populate.EventType.NETHER_LAVA2));
    }

    /** The blocks a chunk's lakes, springs, dungeons and fossils can reach: its population area grown by {@link #REACH}, at every height. */
    static Box reach(int chunkX, int chunkZ, int height) {
        int minX = Box.populationAreaMin(chunkX) - REACH;
        int minZ = Box.populationAreaMin(chunkZ) - REACH;
        int size = Box.POPULATION_AREA_SIZE + 2 * REACH;
        return Box.between(minX, 0, minZ, minX + size - 1, height - 1, minZ + size - 1);
    }

    /**
     * The columns that lava of a chunk in the Nether can still be put into while its population is
     * running: the chunk itself, where the game hides its pockets, and its population area, where
     * it opens its springs. Both are put into rock on all sides or open into a cave, so they reach no further into rock.
     */
    static Box lateLava(int chunkX, int chunkZ) {
        Box area = Box.between(Box.populationAreaMin(chunkX), 0, Box.populationAreaMin(chunkZ),
                Box.populationAreaMin(chunkX) + Box.POPULATION_AREA_SIZE - 1, 0, Box.populationAreaMin(chunkZ) + Box.POPULATION_AREA_SIZE - 1);
        return area.union(Box.between(chunkX << 4, 0, chunkZ << 4, (chunkX << 4) + 15, 0, (chunkZ << 4) + 15));
    }

    /** True when the reach of the chunk's lakes and springs meets a placement that holds its space: one built in parts, or any below a roof. */
    public static boolean shielded(World world, int chunkX, int chunkZ) {
        if (world.isRemote) {
            return false;
        }
        PlacementLedger ledger = Ledgers.of(world);
        return ledger != null && shielded(ledger, reach(chunkX, chunkZ, world.getHeight()), WorldTerrain.roofed(world));
    }

    /** True when the reach meets a placement built in parts, or any in a dimension with a roof: its space, or for an underground one its space, shell or cover. */
    static boolean shielded(PlacementLedger ledger, Box reach, boolean roofed) {
        for (Placement p : DecorationShield.near(ledger, reach)) {
            if ((roofed || p.builtInParts()) && DecorationShield.guards(p, reach)) {
                return true;
            }
        }
        return false;
    }
}
