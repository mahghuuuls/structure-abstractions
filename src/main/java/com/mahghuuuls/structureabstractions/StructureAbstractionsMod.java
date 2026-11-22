package com.mahghuuuls.structureabstractions;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.command.RootCommand;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.ForgeDefinitionEnvironment;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.CandidatePlanner;
import com.mahghuuuls.structureabstractions.generation.NewTerrainTracker;
import com.mahghuuuls.structureabstractions.generation.PlacementBuilder;
import com.mahghuuuls.structureabstractions.generation.StructureWorldGenerator;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

/**
 * Entry point of the Structure Abstractions library. The library runs only on the logical
 * server and registers no content, so clients without it can still join. This class wires the
 * library's parts together over the mod lifecycle and holds no rules of its own.
 */
@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION, acceptableRemoteVersions = "*")
public class StructureAbstractionsMod {

    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    /** Low weight, so the library places its structures early among the world generators of a chunk. */
    private static final int GENERATOR_WEIGHT = 1;

    private DefinitionRegistry definitions;
    private StructureWorldGenerator generator;
    private CandidatePlanner planner;
    private final GenerationStats stats = new GenerationStats();

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        definitions = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
                LOGGER.info(message);
            }

            @Override
            public void warn(String message) {
                LOGGER.warn(message);
            }

            @Override
            public void error(String message) {
                LOGGER.error(message);
            }
        });
        MinecraftForge.EVENT_BUS.post(new StructureRegistrationEvent(definitions));
        definitions.closeAndLoad(new ForgeDefinitionEnvironment());
        NewTerrainTracker newTerrain = new NewTerrainTracker();
        MinecraftForge.EVENT_BUS.register(newTerrain);
        planner = new CandidatePlanner(stats, new PlacementBuilder(stats), newTerrain);
        generator = new StructureWorldGenerator(definitions, planner, LOGGER);
        GameRegistry.registerWorldGenerator(generator, GENERATOR_WEIGHT);
        MinecraftForge.EVENT_BUS.register(this);
    }

    /** Opens each server world's placement records as the world loads, so unreadable data is reported at once. */
    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote && Ledgers.of(event.getWorld()) == null) {
            LOGGER.error("Structure placement is off in dimension " + event.getWorld().provider.getDimension()
                    + " because its saved placement data cannot be read: " + Ledgers.unreadableReason(event.getWorld()));
        }
    }

    /** A new server run starts before its worlds load and generate their spawn areas. */
    @Mod.EventHandler
    public void serverAboutToStart(FMLServerAboutToStartEvent event) {
        stats.reset();
        generator.reset();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new RootCommand(definitions, planner, stats, LOGGER));
    }
}
