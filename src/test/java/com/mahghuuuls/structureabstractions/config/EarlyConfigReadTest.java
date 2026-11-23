package com.mahghuuuls.structureabstractions.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyConfigReadTest {

    /** The shape Forge's config file class writes. */
    private static String file(String adapterLine) {
        return "# Configuration file\n\n"
                + "adapters {\n"
                + "    # Adapter for rexs. Default: true. Takes effect at the next start.\n"
                + "    " + adapterLine + "\n"
                + "}\n\n\n"
                + "general {\n"
                + "    B:rexs=false\n"
                + "    B:clashReports=true\n"
                + "}\n";
    }

    @Test
    void readsTheSwitchInTheAdaptersCategoryOnly() {
        assertTrue(EarlyConfigRead.adapterEnabled(file("B:rexs=true"), "rexs"));
        assertFalse(EarlyConfigRead.adapterEnabled(file("B:rexs=false"), "rexs"));
        assertFalse(EarlyConfigRead.adapterEnabled(file("B:rexs=FALSE"), "rexs"), "letter case does not matter, as in Forge");
        assertFalse(EarlyConfigRead.adapterEnabled(file("B:\"rexs\"=false"), "rexs"), "a quoted name");
        assertTrue(EarlyConfigRead.adapterEnabled(file("B:other=false"), "rexs"), "missing: on");
        assertTrue(EarlyConfigRead.adapterEnabled("general {\n    B:rexs=false\n}\n", "rexs"), "another category's key does not count");
    }

    @Test
    void anInvalidValueCountsAsOnAsLibraryConfigWillUse() {
        assertTrue(EarlyConfigRead.adapterEnabled(file("B:rexs=maybe"), "rexs"));
        assertTrue(EarlyConfigRead.adapterEnabled(file("B:rexs= false"), "rexs"), "Forge replaces a value with spaces too");
    }

    @Test
    void readsTheFileInTheConfigFolder(@TempDir Path dir) throws IOException {
        assertTrue(EarlyConfigRead.adapterEnabled(dir.toFile(), "rexs"), "no file: on");
        Files.write(dir.resolve(ConfigKeys.FILE_NAME), file("B:rexs=false").getBytes(StandardCharsets.UTF_8));
        assertFalse(EarlyConfigRead.adapterEnabled(dir.toFile(), "rexs"));
    }
}
