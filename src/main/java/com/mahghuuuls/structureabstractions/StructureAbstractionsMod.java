package com.mahghuuuls.structureabstractions;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.ForgeDefinitionEnvironment;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;

/**
 * Entry point of the Structure Abstractions library. The library runs only on the logical
 * server and registers no content, so clients without it can still join. This class wires the
 * library's parts together over the mod lifecycle and holds no rules of its own.
 */
@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION, acceptableRemoteVersions = "*")
public class StructureAbstractionsMod {

    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    private DefinitionRegistry definitions;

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
    }
}
