package com.mahghuuuls.structureabstractions.integration;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the library knows about one shipped adapter: the mod it serves, the exact builds it was
 * tested against, its Mixin configuration and the promise it makes to operators (REQ-064).
 */
public final class Adapter {

    private final String id;
    private final String mod;
    private final String targetModId;
    private final Set<String> verifiedSha256;
    private final String mixinConfig;
    private final String libraryFirst;
    private final String externalFirst;
    private final String limits;

    /**
     * @param id             the adapter's name in config and logs, such as {@code rexs}
     * @param mod            the supported mod's name for people
     * @param targetModId    the supported mod's mod ID
     * @param mixinConfig    the adapter's Mixin configuration resource
     * @param verifiedSha256 SHA-256 of every verified build of the supported mod's jar, lower case
     */
    public Adapter(String id, String mod, String targetModId, String mixinConfig, String libraryFirst, String externalFirst,
                   String limits, String... verifiedSha256) {
        this.id = id;
        this.mod = mod;
        this.targetModId = targetModId;
        this.mixinConfig = mixinConfig;
        this.libraryFirst = libraryFirst;
        this.externalFirst = externalFirst;
        this.limits = limits;
        this.verifiedSha256 = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(verifiedSha256)));
    }

    public String id() {
        return id;
    }

    public String mod() {
        return mod;
    }

    public String targetModId() {
        return targetModId;
    }

    public Set<String> verifiedSha256() {
        return verifiedSha256;
    }

    public String mixinConfig() {
        return mixinConfig;
    }

    public String libraryFirst() {
        return libraryFirst;
    }

    public String externalFirst() {
        return externalFirst;
    }

    public String limits() {
        return limits;
    }
}
