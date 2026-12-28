package com.mahghuuuls.structureabstractions.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.minecraftforge.common.config.Property;

/**
 * The settings' defaults and their handling of invalid values, on a map in place of the config
 * file (Forge's file class needs the running game). The file itself is checked in the
 * dedicated-server run.
 */
class LibraryConfigTest {

    /**
     * A map of "category.key" to the text a file would hold. Like Forge's own file, {@code get}
     * silently replaces a value that is not true or false with the default.
     */
    private static final class MapSource implements LibraryConfig.Source {
        final Map<String, Property> values = new HashMap<>();
        int saves;

        void put(String category, String key, String raw) {
            values.put(category + "." + key, new Property(key, raw, Property.Type.BOOLEAN));
        }

        @Override
        public String raw(String category, String key) {
            Property p = values.get(category + "." + key);
            return p == null ? null : p.getString();
        }

        @Override
        public Property get(String category, String key, boolean defaultValue, String comment) {
            Property p = values.computeIfAbsent(category + "." + key, k -> new Property(key, Boolean.toString(defaultValue), Property.Type.BOOLEAN));
            if (!p.isBooleanValue()) {
                p.set(defaultValue);
            }
            return p;
        }

        @Override
        public Property get(String category, String key, List<String> defaultValue, String comment) {
            return values.computeIfAbsent(category + "." + key, k -> new Property(key, defaultValue.toArray(new String[0]), Property.Type.STRING));
        }

        @Override
        public void setCategoryComment(String category, String comment) {
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private final List<String> reports = new ArrayList<>();

    @Test
    void missingValuesGetTheDefaults() {
        MapSource source = new MapSource();
        LibraryConfig config = new LibraryConfig(source, reports::add);
        assertTrue(config.clashReports());
        assertFalse(config.detailedLogging());
        assertFalse(config.developerPausePoints());
        assertTrue(config.structureCreatures());
        assertTrue(reports.isEmpty());
        assertEquals("true", source.values.get(ConfigKeys.GENERAL + "." + ConfigKeys.CLASH_REPORTS).getString());
        assertEquals("false", source.values.get(ConfigKeys.GENERAL + "." + ConfigKeys.DETAILED_LOGGING).getString());
        assertTrue(source.saves > 0, "defaults are written back");
    }

    @Test
    void validValuesAreRead() {
        MapSource source = new MapSource();
        source.put(ConfigKeys.GENERAL, ConfigKeys.DETAILED_LOGGING, "true");
        source.put(ConfigKeys.GENERAL, ConfigKeys.CLASH_REPORTS, "false");
        source.put(ConfigKeys.GENERAL, ConfigKeys.DEVELOPER_PAUSE_POINTS, "true");
        source.put(ConfigKeys.GENERAL, ConfigKeys.STRUCTURE_CREATURES, "false");
        LibraryConfig config = new LibraryConfig(source, reports::add);
        assertTrue(config.detailedLogging());
        assertFalse(config.clashReports());
        assertTrue(config.developerPausePoints());
        assertFalse(config.structureCreatures());
        assertTrue(reports.isEmpty());
    }

    @Test
    void anInvalidValueIsReportedAndReplacedByTheDefault() {
        MapSource source = new MapSource();
        source.put(ConfigKeys.GENERAL, ConfigKeys.DETAILED_LOGGING, "maybe");
        source.put(ConfigKeys.GENERAL, ConfigKeys.CLASH_REPORTS, "nope");
        LibraryConfig config = new LibraryConfig(source, reports::add);
        assertFalse(config.detailedLogging());
        assertTrue(config.clashReports());
        assertEquals(2, reports.size());
        assertTrue(reports.get(1).contains("general.detailedLogging") && reports.get(1).contains("maybe"), reports.get(1));
    }

    @Test
    void aValueWithSpacesIsReportedBecauseForgeReplacesItToo() {
        MapSource source = new MapSource();
        source.put(ConfigKeys.GENERAL, ConfigKeys.CLASH_REPORTS, " false");
        LibraryConfig config = new LibraryConfig(source, reports::add);
        assertTrue(config.clashReports(), "Forge replaced the value with the default");
        assertEquals(1, reports.size());
        assertTrue(reports.get(0).contains("\" false\"") && reports.get(0).contains("remove the spaces"), reports.get(0));
    }

    @Test
    void theNamesOfOtherStructuresAreAListWithTheTwoDungeonsOfTheAether() {
        MapSource source = new MapSource();
        assertEquals(Arrays.asList("SilverDungeon", "GoldDungeon"), new LibraryConfig(source, reports::add).avoidStructures());
        String key = ConfigKeys.GENERAL + "." + ConfigKeys.AVOID_STRUCTURES;
        source.values.put(key, new Property(ConfigKeys.AVOID_STRUCTURES, new String[] {" Tower ", "", "Tower", "Keep"}, Property.Type.STRING));
        assertEquals(Arrays.asList("Tower", "Keep"), new LibraryConfig(source, reports::add).avoidStructures());
        source.values.put(key, new Property(ConfigKeys.AVOID_STRUCTURES, "Tower", Property.Type.STRING));
        assertEquals(Collections.singletonList("Tower"), new LibraryConfig(source, reports::add).avoidStructures(), "written as one value");
        assertTrue(reports.isEmpty());
    }

    @Test
    void adapterSwitchesAreAddedOnByDefaultAndCanBeTurnedOff() {
        MapSource source = new MapSource();
        LibraryConfig config = new LibraryConfig(source, reports::add);
        assertTrue(config.adapterEnabled("rexs"));
        assertEquals("true", source.values.get(ConfigKeys.ADAPTERS + ".rexs").getString());
        source.put(ConfigKeys.ADAPTERS, "rexs", "false");
        assertFalse(config.adapterEnabled("rexs"));
        source.put(ConfigKeys.ADAPTERS, "rexs", "off");
        assertTrue(config.adapterEnabled("rexs"), "an invalid switch falls back to on");
        assertEquals(1, reports.size());
    }
}
