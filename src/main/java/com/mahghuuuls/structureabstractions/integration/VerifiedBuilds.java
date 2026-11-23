package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Identifies a supported mod's build by the SHA-256 of its jar (ARC-007), since version strings
 * are unreliable. Each file is hashed at most once per start.
 */
public final class VerifiedBuilds {

    private static final Map<File, String> HASHES = new HashMap<>();

    private VerifiedBuilds() {
    }

    /** True when the source is a jar whose SHA-256 is one of the adapter's verified builds. */
    static boolean verified(Adapter adapter, @Nullable File source) {
        String hash = sha256(source);
        return hash != null && adapter.verifiedSha256().contains(hash);
    }

    /** The file's SHA-256 in lower-case hex, or null for a missing file, a folder or a read error. */
    @Nullable
    static synchronized String sha256(@Nullable File source) {
        if (source == null || !source.isFile()) {
            return null;
        }
        if (HASHES.containsKey(source)) {
            return HASHES.get(source);
        }
        String hash;
        try (InputStream in = Files.newInputStream(source.toPath())) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format("%02x", b));
            }
            hash = hex.toString();
        } catch (IOException | NoSuchAlgorithmException e) {
            hash = null;
        }
        HASHES.put(source, hash);
        return hash;
    }
}
