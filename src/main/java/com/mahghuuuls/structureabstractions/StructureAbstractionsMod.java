package com.mahghuuuls.structureabstractions;

import java.io.IOException;
import java.util.Arrays;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.mahghuuuls.structureabstractions.api.StructureAbstractionsApi;
import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.clash.ClashMonitor;
import com.mahghuuuls.structureabstractions.command.CommandRegistration;
import com.mahghuuuls.structureabstractions.config.LibraryConfig;
import com.mahghuuuls.structureabstractions.creatures.CreaturePlaces;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.ForgeDefinitionEnvironment;
import com.mahghuuuls.structureabstractions.definition.JarTemplates;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.BuiltBlocks;
import com.mahghuuuls.structureabstractions.generation.AvoidedNames;
import com.mahghuuuls.structureabstractions.generation.CandidatePlanner;
import com.mahghuuuls.structureabstractions.generation.FeatureShield;
import com.mahghuuuls.structureabstractions.generation.ChestLoot;
import com.mahghuuuls.structureabstractions.generation.MarkerHandoff;
import com.mahghuuuls.structureabstractions.generation.NewTerrainTracker;
import com.mahghuuuls.structureabstractions.generation.OwnLootTables;
import com.mahghuuuls.structureabstractions.generation.PartBuilder;
import com.mahghuuuls.structureabstractions.generation.PlacedTemplates;
import com.mahghuuuls.structureabstractions.generation.PlacementBuilder;
import com.mahghuuuls.structureabstractions.generation.PreviewTools;
import com.mahghuuuls.structureabstractions.generation.RecoveryService;
import com.mahghuuuls.structureabstractions.generation.RequestService;
import com.mahghuuuls.structureabstractions.generation.ServerRunRules;
import com.mahghuuuls.structureabstractions.generation.StructureWorldGenerator;
import com.mahghuuuls.structureabstractions.generation.TerrainPreview;
import com.mahghuuuls.structureabstractions.generation.DecorationShield;
import com.mahghuuuls.structureabstractions.generation.VisitedLand;
import com.mahghuuuls.structureabstractions.generation.VanillaStructureIndex;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import com.mahghuuuls.structureabstractions.integration.AdapterRegistry;
import com.mahghuuuls.structureabstractions.ledger.BuildStamps;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import javax.annotation.Nullable;

import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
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

    private static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    /** Low weight, so the library places its structures early among the world generators of a chunk. */
    private static final int GENERATOR_WEIGHT = 1;

    private DefinitionRegistry definitions;
    private StructureWorldGenerator generator;
    private CandidatePlanner planner;
    private NewTerrainTracker newTerrain;
    private MarkerHandoff handoff;
    private PreviewTools previews;
    private RecoveryService recovery;
    private OwnLootTables ownLoot;
    private ServerRunRules rules;
    private PlacedTemplates placed;
    private ClashMonitor clash;
    private CreaturePlaces creatures;
    private final GenerationStats stats = new GenerationStats();
    private LibraryConfig config;
    private AvoidedNames avoided;
    private PackTemplates packTemplates;
    private DiagnosticLog log;
    /** The last write of the request file failed, and the log says so. */
    private boolean requestsNotSaved;
    private CommandRegistration commands;
    private AdapterRegistry adapters;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        log = new DiagnosticLog(new DiagnosticLog.Sink() {
            @Override
            public void info(String message) {
                LOGGER.info(message);
            }

            @Override
            public void warn(String message) {
                LOGGER.warn(message);
            }

            @Override
            public void warn(String message, Throwable cause) {
                LOGGER.warn(message, cause);
            }

            @Override
            public void error(String message, Throwable cause) {
                LOGGER.error(message, cause);
            }
        }, false);
        config = LibraryConfig.load(event.getModConfigurationDirectory(), log::failure);
        packTemplates = PackTemplates.inConfigFolder(event.getModConfigurationDirectory());
        log.setDetailed(config.detailedLogging());
        adapters = AdapterRegistry.start(config, log, stats);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        adapters.confirmHooks();
        definitions = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
                log.startup(message);
            }

            @Override
            public void warn(String message) {
                log.failure(message);
            }

            @Override
            public void error(String message) {
                log.refusedRegistration(message);
            }
        });
        MinecraftForge.EVENT_BUS.post(new StructureRegistrationEvent(definitions));
        definitions.closeAndLoad(new ForgeDefinitionEnvironment(OwnLootTables::problem), new JarTemplates(), packTemplates);
        newTerrain = new NewTerrainTracker(stats);
        MinecraftForge.EVENT_BUS.register(newTerrain);
        VisitedLand visited = new VisitedLand();
        MinecraftForge.EVENT_BUS.register(visited);
        placed = new PlacedTemplates(definitions);
        clash = new ClashMonitor(config::clashReports, stats, log, Ledgers::of, p -> {
            Template t = placed.same(p);
            return t == null ? null : BuiltBlocks.of(t, p);
        });
        BuildStamps stamps = new BuildStamps();
        MinecraftForge.EVENT_BUS.register(stamps);
        creatures = new CreaturePlaces(definitions::get, Ledgers::of, log, config.structureCreatures());
        MinecraftForge.EVENT_BUS.register(creatures);
        PlacementBuilder.Listener listener = new PlacementBuilder.Listener() {
            @Override
            public void written(World world, Placement placement, Template template, @Nullable Box columns) {
                creatures.written(world, placement, template, columns);
            }

            @Override
            public void completed(World world, PlacementLedger ledger, Placement placement) {
                clash.completed(world, ledger, placement);
            }
        };
        ownLoot = new OwnLootTables(definitions.lootFiles(), log::failure);
        MinecraftForge.EVENT_BUS.register(ownLoot);
        rules = new ServerRunRules(definitions, ownLoot, log::failure);
        ChestLoot chests = new ChestLoot(placed, rules, log);
        PlacementBuilder builder = new PlacementBuilder(stats, log, config::developerPausePoints, stamps, chests, listener);
        TerrainPreview preview = new TerrainPreview(stats, log, definitions.widestLand());
        handoff = new MarkerHandoff(placed, chests, stats, log);
        MinecraftForge.EVENT_BUS.register(handoff);
        avoided = new AvoidedNames(config.avoidStructures(), LibraryConfig.DEFAULT_AVOID_STRUCTURES, log::failure);
        VanillaStructureIndex known = new VanillaStructureIndex(avoided);
        PartBuilder parts = new PartBuilder(placed, stats, log, newTerrain, handoff, stamps, listener, known);
        MinecraftForge.EVENT_BUS.register(parts);
        MinecraftForge.TERRAIN_GEN_BUS.register(new FeatureShield(stats));
        AdapterHook.keepLiquidOutWhere(FeatureShield::shielded);
        AdapterHook.keepGroundWhere(DecorationShield::holds);
        DecorationShield decoration = new DecorationShield(stats);
        MinecraftForge.TERRAIN_GEN_BUS.register(decoration);
        MinecraftForge.ORE_GEN_BUS.register(decoration);
        planner = new CandidatePlanner(stats, log, builder, parts, newTerrain, visited, preview, known, rules);
        previews = new PreviewTools(preview);
        MinecraftForge.EVENT_BUS.register(previews.check());
        recovery = new RecoveryService(placed, builder, log);
        generator = new StructureWorldGenerator(definitions, planner, log);
        StructureAbstractionsApi.provide(new RequestService(definitions, planner, rules, stats, log));
        GameRegistry.registerWorldGenerator(generator, GENERATOR_WEIGHT);
        // The highest weight runs last, after every other generator of the same chunk.
        GameRegistry.registerWorldGenerator(clash, Integer.MAX_VALUE);
        commands = new CommandRegistration(definitions, rules, placed, planner, stats, log, adapters, previews, creatures);
        MinecraftForge.EVENT_BUS.register(this);
    }

    /**
     * Opens each server world's placement records as the world loads, so unreadable data is
     * reported at once, and hands its unfinished placements to recovery.
     */
    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.getWorld().isRemote) {
            return;
        }
        // A world without new land asks nobody else, and its warnings must come too.
        rules.check(event.getWorld());
        PlacementLedger ledger = Ledgers.of(event.getWorld());
        if (ledger == null) {
            log.unreadableRecords(event.getWorld().provider.getDimension(), Ledgers.unreadableReason(event.getWorld()));
        } else {
            recovery.worldLoaded(event.getWorld(), ledger);
            clash.worldLoaded(event.getWorld(), ledger);
        }
    }

    /** The game saves a world, also when a dimension unloads or the server stops: changed requested placements are saved too. */
    @SubscribeEvent
    public void onWorldSave(WorldEvent.Save event) {
        if (event.getWorld().isRemote) {
            return;
        }
        try {
            Ledgers.saveRequests(event.getWorld());
            requestsNotSaved = false;
        } catch (IOException e) {
            if (!requestsNotSaved) {
                log.failure("The placement request file could not be written; it is tried again at every save, and this is not repeated: " + e);
            }
            requestsNotSaved = true;
        }
    }

    /** A world that unloads takes its paused builds with it (pause points only). */
    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) {
            planner.builder().forget(event.getWorld());
            handoff.forget(event.getWorld());
            recovery.forget(event.getWorld());
            clash.forget(event.getWorld());
            previews.worldUnloaded(event.getWorld());
        }
    }

    /** Paused builds go on at the end of a server tick, when an operator asked for it (pause points only). */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            recovery.tick(Ledgers::of);
            planner.builder().resumeRequested();
            handoff.tick();
            planner.parts().tick();
            creatures.tick();
            clash.tick(Arrays.asList(FMLCommonHandler.instance().getMinecraftServerInstance().worlds));
        }
    }

    /** A new server run starts before its worlds load and generate their spawn areas. */
    @Mod.EventHandler
    public void serverAboutToStart(FMLServerAboutToStartEvent event) {
        stats.reset();
        log.reset();
        planner.builder().reset();
        ownLoot.reset();
        rules.reset();
        newTerrain.forgetPopulations();
        handoff.reset();
        planner.parts().reset();
        recovery.reset();
        placed.reset();
        clash.reset();
        creatures.reset();
        previews.reset();
        avoided.reset();
        requestsNotSaved = false;
        // A setting changed by command lasts until the next start, also in single player.
        log.setDetailed(config.detailedLogging());
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        commands.register(event);
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        definitions.checkDimensions();
        commands.checkAfterStart(FMLCommonHandler.instance().getMinecraftServerInstance());
    }

    /** Also called when the game stops before this library is set up, for example because another mod failed or the port is taken. */
    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        if (rules != null) {
            ownLoot.reset();
            rules.reset();
        }
        if (placed != null) {
            placed.reset();
        }
        if (creatures != null) {
            creatures.reset();
        }
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        creatures.stopping();
        String line = avoided.neverFound(FMLCommonHandler.instance().getMinecraftServerInstance().worlds);
        if (line != null) {
            log.startup(line);
        }
    }
}
