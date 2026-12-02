package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;

import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Tells the statistics when a chunk's own population starts and ends, so a preview made while a
 * population is still running around it (a population that made a neighbour generate and
 * populate inside it) can be counted. A generator that does not post these events is not seen.
 */
public final class PopulationWatch {

    private final GenerationStats stats;

    public PopulationWatch(GenerationStats stats) {
        this.stats = stats;
    }

    @SubscribeEvent
    public void onPopulateStart(PopulateChunkEvent.Pre event) {
        if (!event.getWorld().isRemote) {
            stats.populationStarted();
        }
    }

    @SubscribeEvent
    public void onPopulateEnd(PopulateChunkEvent.Post event) {
        if (!event.getWorld().isRemote) {
            stats.populationEnded();
        }
    }
}
