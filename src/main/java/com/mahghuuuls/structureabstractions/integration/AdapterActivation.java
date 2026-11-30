package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Decides whether each adapter is on, in one place. With a Mixin runtime, the
 * late Mixin loader asks before it queues an adapter's Mixins and the answer is kept; without
 * one, nothing asks and an adapter that needs Mixins reports the runtime as missing. The reasons
 * to stay off, first match wins: the supported mod is not installed; the adapter is switched off
 * in the config file; the adapter needs Mixins and there is no Mixin runtime. Otherwise the
 * adapter is on: "active" for a verified build, "active: untested build" for any other build.
 * Either way it acts only after {@link AdapterRegistry#confirmHooks} found that every hook fits
 * the installed build; when one does not, the adapter is "off: hook did not attach".
 */
public final class AdapterActivation {

    static final String ACTIVE = "active";
    static final String UNTESTED = "active: untested build";
    static final String DISABLED = "off: disabled in config";
    static final String NO_MIXIN_RUNTIME = "off: Mixin runtime missing";
    static final String HOOK_NOT_ATTACHED = "off: hook did not attach";
    static final String FAILED = "off: failed: ";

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

    /** True for a state in which the adapter's hooks may act. */
    static boolean on(@Nullable String state) {
        return ACTIVE.equals(state) || UNTESTED.equals(state);
    }

    /**
     * The state once the hooks were checked: the decided state when the adapter is off or every
     * hook fits, otherwise off, naming the first hook that does not fit.
     *
     * @param unfit null when every hook fits
     */
    static String afterHookCheck(String decided, @Nullable String unfit) {
        return on(decided) && unfit != null ? HOOK_NOT_ATTACHED + " (" + unfit + ")" : decided;
    }

    /** The state of an adapter turned off by an error. */
    static String failed(Throwable cause) {
        return FAILED + cause;
    }

    /** True for a state whose startup line is a WARN: an untested build, or a hook that did not attach. */
    static boolean warns(String state) {
        return UNTESTED.equals(state) || state.startsWith(HOOK_NOT_ATTACHED);
    }

    /** Called by the late Mixin loader: true when the adapter's Mixins may be queued. */
    static synchronized boolean atLateLoad(Adapter adapter, Environment env) {
        String state = decide(adapter, env, true);
        AT_LATE_LOAD.put(adapter.id(), state);
        return on(state);
    }

    /** Called by the late Mixin loader when deciding failed: the adapter stays off and says why. */
    static synchronized void lateLoadFailed(Adapter adapter, Throwable cause) {
        AT_LATE_LOAD.put(adapter.id(), failed(cause));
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
        return VerifiedBuilds.verified(adapter, source) ? ACTIVE : UNTESTED;
    }

    static String notInstalled(Adapter adapter) {
        return "off: " + adapter.mod() + " not installed";
    }

    /** Forgets the late loader's answers; for tests only. */
    static synchronized void clearForTests() {
        AT_LATE_LOAD.clear();
    }
}
