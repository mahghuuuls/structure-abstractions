package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Decides whether each adapter is on, in one place (ARC-007). With a Mixin runtime, the late
 * Mixin loader asks before it queues an adapter's Mixins and the answer is kept; without one,
 * nothing asks and an adapter that needs Mixins reports the runtime as missing. The reasons,
 * first match wins: the supported mod is not installed; the adapter is switched off in the
 * config file; the adapter needs Mixins and there is no Mixin runtime; the installed build is not
 * a verified build. Otherwise the adapter is active. An adapter without Mixins is decided at
 * startup.
 */
public final class AdapterActivation {

    static final String ACTIVE = "active";
    static final String DISABLED = "off: disabled in config";
    static final String NO_MIXIN_RUNTIME = "off: Mixin runtime missing";
    static final String UNVERIFIED = "off: unverified build";

    /** What the running game says about an adapter's supported mod and switch. */
    interface Environment {
        /** The jar or folder the supported mod was loaded from, or null when it is not installed. */
        @Nullable
        File targetSource(String modId);

        boolean switchedOn(String adapter);
    }

    private static final Map<String, String> AT_LATE_LOAD = new HashMap<>();

    private AdapterActivation() {
    }

    /** Called by the late Mixin loader: true when the adapter's Mixins may be queued. */
    static synchronized boolean atLateLoad(Adapter adapter, Environment env) {
        String state = decide(adapter, env, true);
        AT_LATE_LOAD.put(adapter.id(), state);
        return ACTIVE.equals(state);
    }

    /** Called by the late Mixin loader when deciding failed: the adapter stays off and says why. */
    static synchronized void lateLoadFailed(Adapter adapter, Throwable cause) {
        AT_LATE_LOAD.put(adapter.id(), "off: failed: " + cause);
    }

    /** The adapter's state at startup: the late loader's answer, or the answer without a Mixin runtime. */
    static synchronized String atStartup(Adapter adapter, Environment env) {
        String state = AT_LATE_LOAD.get(adapter.id());
        return state != null ? state : decide(adapter, env, false);
    }

    static String decide(Adapter adapter, Environment env, boolean mixinRuntime) {
        File source = env.targetSource(adapter.targetModId());
        if (source == null) {
            return notInstalled(adapter);
        }
        if (!env.switchedOn(adapter.id())) {
            return DISABLED;
        }
        if (!mixinRuntime && adapter.mixinConfig() != null) {
            return NO_MIXIN_RUNTIME;
        }
        return VerifiedBuilds.verified(adapter, source) ? ACTIVE : UNVERIFIED;
    }

    static String notInstalled(Adapter adapter) {
        return "off: " + adapter.mod() + " not installed";
    }

    /** Forgets the late loader's answers; for tests only. */
    static synchronized void clearForTests() {
        AT_LATE_LOAD.clear();
    }
}
