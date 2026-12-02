package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.world.World;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.OreGenEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Keeps the game's dungeons, fossils and gravel veins out of underground placements: from its
 * reservation on and while it holds its space, a chunk's dungeon, fossil or gravel vein is denied
 * when its reach ({@link FeatureShield#reach}) meets the structure space, shell or cover of an
 * underground placement, as the placement was approved with them. A gravel vein is denied because
 * it can put gravel over an open pocket in the shell, which then no longer holds; the other ores
 * are not denied. Lakes and springs are {@link FeatureShield}'s, for every placement built in
 * parts, underground ones included. The shield asks the ledger only, loads nothing and holds no
 * state. Generators that do not post the Forge events are not covered.
 *
 * <p>It is registered on the terrain generation bus (population and decoration events) and on the
 * ore generation bus (gravel veins); each bus calls only the handlers of its own events.
 */
public final class UndergroundShield {

    private final GenerationStats stats;

    public UndergroundShield(GenerationStats stats) {
        this.stats = stats;
    }

    @SubscribeEvent
    public void onPopulate(PopulateChunkEvent.Populate event) {
        String feature = populateFeature(event.getType());
        if (feature != null && event.getResult() != Event.Result.DENY && shielded(event.getWorld(), event.getChunkX(), event.getChunkZ())) {
            event.setResult(Event.Result.DENY);
            stats.undergroundFeatureDenied(feature);
        }
    }

    @SubscribeEvent
    public void onDecorate(DecorateBiomeEvent.Decorate event) {
        String feature = decorateFeature(event.getType());
        if (feature != null && event.getResult() != Event.Result.DENY
                && shielded(event.getWorld(), event.getChunkPos().x, event.getChunkPos().z)) {
            event.setResult(Event.Result.DENY);
            stats.undergroundFeatureDenied(feature);
        }
    }

    /** Gravel veins are posted with the ores, on the ore generation bus, at the chunk's corner. */
    @SubscribeEvent
    public void onOre(OreGenEvent.GenerateMinable event) {
        String feature = oreFeature(event.getType());
        if (feature != null && event.getResult() != Event.Result.DENY
                && shielded(event.getWorld(), event.getPos().getX() >> 4, event.getPos().getZ() >> 4)) {
            event.setResult(Event.Result.DENY);
            stats.undergroundFeatureDenied(feature);
        }
    }

    /** The ore generation the shield denies: gravel veins only; null for every ore and other vein. */
    @Nullable
    static String oreFeature(OreGenEvent.GenerateMinable.EventType type) {
        return type == OreGenEvent.GenerateMinable.EventType.GRAVEL ? "gravel vein" : null;
    }

    /** The population features the shield denies: dungeons; null for any other (lakes are {@link FeatureShield}'s). */
    @Nullable
    static String populateFeature(PopulateChunkEvent.Populate.EventType type) {
        return type == PopulateChunkEvent.Populate.EventType.DUNGEON ? "dungeon" : null;
    }

    /** The decoration features the shield denies: fossils; null for any other (springs are {@link FeatureShield}'s). */
    @Nullable
    static String decorateFeature(DecorateBiomeEvent.Decorate.EventType type) {
        return type == DecorateBiomeEvent.Decorate.EventType.FOSSIL ? "fossil" : null;
    }

    private static boolean shielded(World world, int chunkX, int chunkZ) {
        if (world.isRemote) {
            return false;
        }
        PlacementLedger ledger = Ledgers.of(world);
        return ledger != null && shielded(ledger, FeatureShield.reach(chunkX, chunkZ, world.getHeight()));
    }

    /** True when the reach meets the structure space, shell or cover of an underground placement. */
    static boolean shielded(PlacementLedger ledger, Box reach) {
        for (Placement p : near(ledger, reach)) {
            if (p.mode() == StructureTypeSpec.PlacementMode.UNDERGROUND && guards(p, reach)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The placements holding space near the box, asked wide enough and at every height that every
     * underground placement whose shell or cover meets it is among them; {@link #guards} decides.
     */
    static List<Placement> near(PlacementLedger ledger, Box box) {
        int around = ledger.widestShell();
        return ledger.holdingIn(Box.between(box.minX() - around, 0, box.minZ() - around, box.maxX() + around, ChunkSummary.HEIGHT - 1,
                box.maxZ() + around));
    }

    /** True when the underground placement's structure space, shell or cover, as approved, meets the box. */
    static boolean guards(Placement p, Box box) {
        List<Box> spaceAtZero = new ArrayList<>();
        for (Box b : p.structureSpace().boxes()) {
            spaceAtZero.add(b.offset(0, -p.anchorY(), 0));
        }
        for (Box g : UndergroundFit.guarded(spaceAtZero, p.anchorY(), p.planShell(), p.planCover())) {
            if (g.intersects(box)) {
                return true;
            }
        }
        return false;
    }
}
