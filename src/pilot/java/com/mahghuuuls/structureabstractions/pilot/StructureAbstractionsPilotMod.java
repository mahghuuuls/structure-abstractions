package com.mahghuuuls.structureabstractions.pilot;

import net.minecraftforge.fml.common.Mod;

/**
 * Test-only consumer of the Structure Abstractions library. It may use only the library's public
 * API, as an outside mod would, so it proves that API from the outside. Never published.
 */
@Mod(modid = StructureAbstractionsPilotMod.MOD_ID, name = "Structure Abstractions Pilot", version = "1.0.0",
        dependencies = "required-after:structureabstractions", acceptableRemoteVersions = "*")
public class StructureAbstractionsPilotMod {

    public static final String MOD_ID = "structureabstractionspilot";

}
