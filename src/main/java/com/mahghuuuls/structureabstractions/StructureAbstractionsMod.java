package com.mahghuuuls.structureabstractions;

import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Entry point of the Structure Abstractions library. The library runs only on the logical
 * server and registers no content, so clients without it can still join.
 */
@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION, acceptableRemoteVersions = "*")
public class StructureAbstractionsMod {

    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

}
