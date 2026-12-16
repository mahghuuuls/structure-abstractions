package com.mahghuuuls.structureabstractions.config;

import java.io.File;
import java.util.function.Consumer;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

/**
 * Owns every library setting and its default, read from the server-side file
 * {@code config/structureabstractions.cfg} (names in {@link ConfigKeys}). A value that is not
 * valid is reported and replaced by its default in the file. Read once at pre-initialization;
 * a change to the file takes effect at the next start. Per-structure-type values are not here:
 * they come only from the consuming mod.
 */
public final class LibraryConfig {

    static final boolean DEFAULT_CLASH_REPORTS = true;
    static final boolean DEFAULT_DETAILED_LOGGING = false;
    static final boolean DEFAULT_DEVELOPER_PAUSE_POINTS = false;
    static final boolean DEFAULT_ADAPTER = true;

    /** Where the settings are kept: the Forge config file in the game, a map in tests. */
    interface Source {
        /** The setting's text as written, before anything is fixed, or null when it is missing. */
        String raw(String category, String key);

        /**
         * The setting, created with the default value and comment when it is missing. Like Forge's
         * own file, it may already have replaced a value that is not true or false.
         */
        Property get(String category, String key, boolean defaultValue, String comment);

        void setCategoryComment(String category, String comment);

        /** Writes the settings back when anything changed. */
        void save();
    }

    private final Source file;
    private final Consumer<String> report;
    private final boolean clashReports;
    private final boolean detailedLogging;
    private final boolean developerPausePoints;

    LibraryConfig(Source file, Consumer<String> report) {
        this.file = file;
        this.report = report;
        file.setCategoryComment(ConfigKeys.ADAPTERS, "One switch per supported mod. A change takes effect at the next start, because adapters are applied while the game loads.");
        clashReports = read(ConfigKeys.GENERAL, ConfigKeys.CLASH_REPORTS, DEFAULT_CLASH_REPORTS,
                "Report other generation that changes a finished library structure (operator log only).");
        detailedLogging = read(ConfigKeys.GENERAL, ConfigKeys.DETAILED_LOGGING, DEFAULT_DETAILED_LOGGING,
                "Log one line per structure candidate: chunk, structure type and the decision; and one per request of a mod that is not ready."
                        + " Off: no line per candidate or chunk.");
        developerPausePoints = read(ConfigKeys.GENERAL, ConfigKeys.DEVELOPER_PAUSE_POINTS, DEFAULT_DEVELOPER_PAUSE_POINTS,
                "Developer use only: pause construction at fixed points so interrupted-construction checks can run.");
        save();
    }

    /**
     * Reads the file, creating it with the defaults when it is missing.
     *
     * @param report receives one message per value that was not valid and was replaced by its default
     */
    public static LibraryConfig load(File configFolder, Consumer<String> report) {
        Configuration file = new Configuration(new File(configFolder, ConfigKeys.FILE_NAME));
        return new LibraryConfig(new Source() {
            @Override
            public String raw(String category, String key) {
                return file.hasKey(category, key) ? file.getCategory(category).get(key).getString() : null;
            }

            @Override
            public Property get(String category, String key, boolean defaultValue, String comment) {
                return file.get(category, key, defaultValue, comment);
            }

            @Override
            public void setCategoryComment(String category, String comment) {
                file.setCategoryComment(category, comment);
            }

            @Override
            public void save() {
                if (file.hasChanged()) {
                    file.save();
                }
            }
        }, report);
    }

    public boolean clashReports() {
        return clashReports;
    }

    public boolean detailedLogging() {
        return detailedLogging;
    }

    public boolean developerPausePoints() {
        return developerPausePoints;
    }

    /**
     * Whether the adapter with this name is switched on; adds the switch to the file, on by
     * default, the first time an adapter asks.
     */
    public boolean adapterEnabled(String adapter) {
        boolean value = read(ConfigKeys.ADAPTERS, adapter, DEFAULT_ADAPTER, "Adapter for " + adapter + ".");
        save();
        return value;
    }

    private boolean read(String category, String key, boolean defaultValue, String comment) {
        // Forge replaces a value that is not true or false without a word, so the text is read first.
        String raw = file.raw(category, key);
        // The source has already replaced an invalid value with the default; it is written back by save().
        Property p = file.get(category, key, defaultValue, comment + " Default: " + defaultValue + ". Takes effect at the next start.");
        // The same test as Forge's (no trimming), so every value Forge replaces is reported.
        if (raw != null && !"true".equalsIgnoreCase(raw) && !"false".equalsIgnoreCase(raw)) {
            boolean spaces = "true".equalsIgnoreCase(raw.trim()) || "false".equalsIgnoreCase(raw.trim());
            report.accept("Config value " + category + "." + key + " = \"" + raw + "\" is not true or false"
                    + (spaces ? " (remove the spaces around it)" : "") + "; using the default " + defaultValue + ".");
            return defaultValue;
        }
        return p.getBoolean();
    }

    private void save() {
        file.save();
    }
}
