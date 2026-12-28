package com.mahghuuuls.structureabstractions.config;

import com.mahghuuuls.structureabstractions.Tags;

/**
 * The names in the library's config file, defined once. {@link LibraryConfig} uses them, and the
 * early adapter-switch read that runs before Forge config loads must use them too.
 */
public final class ConfigKeys {

    /** The file {@code config/structureabstractions.cfg}. */
    public static final String FILE_NAME = Tags.MOD_ID + ".cfg";

    public static final String GENERAL = "general";
    public static final String ADAPTERS = "adapters";

    public static final String CLASH_REPORTS = "clashReports";
    public static final String STRUCTURE_CREATURES = "structureCreatures";
    public static final String DETAILED_LOGGING = "detailedLogging";
    public static final String AVOID_STRUCTURES = "avoidStructures";
    public static final String DEVELOPER_PAUSE_POINTS = "developerPausePoints";

    private ConfigKeys() {
    }
}
