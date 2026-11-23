package com.mahghuuuls.structureabstractions.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Reads an adapter switch from the config file's text before Forge's config loading runs, for
 * the late Mixin loader (ARC-007). It uses the names in {@link ConfigKeys} and the same defaults
 * as {@link LibraryConfig}: a switch that is missing, or not exactly true or false, counts as on.
 * Reporting an invalid value is left to {@link LibraryConfig}, which reads the same file later in
 * the same start.
 */
public final class EarlyConfigRead {

    private EarlyConfigRead() {
    }

    /** Whether the adapter's switch in the config folder's library file is on. */
    public static boolean adapterEnabled(File configDir, String adapter) {
        File file = new File(configDir, ConfigKeys.FILE_NAME);
        if (!file.isFile()) {
            return LibraryConfig.DEFAULT_ADAPTER;
        }
        try {
            return adapterEnabled(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), adapter);
        } catch (IOException e) {
            return LibraryConfig.DEFAULT_ADAPTER;
        }
    }

    /** Whether the adapter's switch in the given file text is on. */
    static boolean adapterEnabled(String text, String adapter) {
        boolean inAdapters = false;
        int depth = 0;
        for (String raw : text.split("\r?\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.endsWith("{")) {
                String name = unquote(line.substring(0, line.length() - 1).trim());
                depth++;
                inAdapters = depth == 1 && name.equals(ConfigKeys.ADAPTERS);
                continue;
            }
            if (line.equals("}")) {
                depth = Math.max(0, depth - 1);
                inAdapters = false;
                continue;
            }
            if (!inAdapters || !line.startsWith("B:")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                continue;
            }
            if (unquote(line.substring(2, eq).trim()).equals(adapter)) {
                // Forge's own test: exactly true or false, any letter case, nothing around it.
                String value = raw.substring(raw.indexOf('=') + 1);
                if ("false".equalsIgnoreCase(value)) {
                    return false;
                }
                return LibraryConfig.DEFAULT_ADAPTER;
            }
        }
        return LibraryConfig.DEFAULT_ADAPTER;
    }

    private static String unquote(String s) {
        return s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }
}
