package com.mahghuuuls.structureabstractions.integration;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import javax.annotation.Nullable;

/**
 * What the library knows about one shipped adapter: the mod it serves, the exact builds it was
 * tested against, how it hooks in (a Mixin configuration, or event handlers it starts when it is
 * active) and the promise it makes to operators.
 */
public final class Adapter {

    private final String id;
    private final String mod;
    private final String targetModId;
    private final Set<String> verifiedSha256;
    @Nullable
    private final String mixinConfig;
    @Nullable
    private final Runnable startEvents;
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
        this(id, mod, targetModId, mixinConfig, null, libraryFirst, externalFirst, limits, verifiedSha256);
    }

    /**
     * An adapter that needs no Mixin: its supported mod posts events it can act on.
     *
     * @param startEvents registers the adapter's event handlers; run once, only when the adapter
     *                    is active, so the supported mod's classes load only then
     */
    public Adapter(String id, String mod, String targetModId, Runnable startEvents, String libraryFirst, String externalFirst,
                   String limits, String... verifiedSha256) {
        this(id, mod, targetModId, null, startEvents, libraryFirst, externalFirst, limits, verifiedSha256);
    }

    private Adapter(String id, String mod, String targetModId, @Nullable String mixinConfig, @Nullable Runnable startEvents,
                    String libraryFirst, String externalFirst, String limits, String[] verifiedSha256) {
        this.id = id;
        this.mod = mod;
        this.targetModId = targetModId;
        this.mixinConfig = mixinConfig;
        this.startEvents = startEvents;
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

    /** The adapter's Mixin configuration, or null when it needs no Mixin. */
    @Nullable
    public String mixinConfig() {
        return mixinConfig;
    }

    /** Registers the adapter's event handlers, or null when it has none. */
    @Nullable
    public Runnable startEvents() {
        return startEvents;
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
