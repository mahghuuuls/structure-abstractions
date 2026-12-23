package com.mahghuuuls.structureabstractions.pilot;

import java.util.EnumSet;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent.Populate.EventType;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Logs every lava, fire, glowstone and magma feature of the Nether that a chunk is still allowed to
 * make after all other listeners answered. Read with the library's approvals in the same log, it
 * tells whether a feature ran near a placement after its reservation.
 */
public final class AllowedFeatures {

    private static final Logger LOGGER = LogManager.getLogger("Structure Abstractions Pilot");
    private static final Set<EventType> WATCHED = EnumSet.of(EventType.NETHER_LAVA, EventType.NETHER_LAVA2, EventType.FIRE, EventType.GLOWSTONE,
            EventType.NETHER_MAGMA);

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPopulate(PopulateChunkEvent.Populate event) {
        if (!event.getWorld().isRemote && WATCHED.contains(event.getType()) && event.getResult() != Event.Result.DENY) {
            LOGGER.info("pilot feature {} {} {} in {}", event.getType(), event.getChunkX(), event.getChunkZ(), event.getWorld().provider.getDimension());
        }
    }
}
