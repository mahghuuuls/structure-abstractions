package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.config.LibraryConfig;
import com.mahghuuuls.structureabstractions.diagnostics.AdapterStatus;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

/**
 * The adapters' state for this start, and the one place their hooks report to. At startup it
 * works out each adapter's state; at post-initialization, before any world loads, it confirms
 * that the hooks of each adapter that may be on fit the installed build ({@link HookCheck}),
 * then logs one line per adapter: INFO for active or off with the reason, WARN for active on an
 * untested build or off because a hook did not attach. No hook acts before that.
 * Adapter hooks reach
 * it only through {@link AdapterHook}, which asks {@link #active} before it acts, reports each
 * gate decision through {@link #decided}, and reports any error through {@link #failed}, which
 * turns that adapter off for the rest of the start with one WARN line, so the supported mod goes
 * on unchanged.
 */
public final class AdapterRegistry implements AdapterStatus {

    /**
     * Developer switch: {@code -Dstructureabstractions.dev.failAdapter=<adapter>} makes that
     * adapter's hook fail inside its own guard, to test error containment. Off unless set.
     */
    static final String FAIL_PROPERTY = "structureabstractions.dev.failAdapter";

    @Nullable
    private static volatile AdapterRegistry current;

    private final DiagnosticLog log;
    private final GenerationStats stats;
    private final Map<String, String> decided = new LinkedHashMap<>();
    /** Written at {@link #confirmHooks} and by {@link #failed}; read by every hook, so without a lock. */
    private final Map<String, String> states = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<Adapter> adapters = new ArrayList<>();
    private AdapterActivation.Environment env;

    /** Checks that an adapter's hooks fit the installed build of its mod; a test can stand in for it. */
    @FunctionalInterface
    interface HookConfirmer {
        /** Null when every hook fits; otherwise the first that does not. */
        @Nullable
        String unfit(Adapter adapter);
    }

    AdapterRegistry(DiagnosticLog log, GenerationStats stats) {
        this.log = log;
        this.stats = stats;
    }

    /**
     * Works out every adapter's state, writes the adapter switches to the config file and makes
     * this registry the one the hooks report to. No adapter acts until {@link #confirmHooks()}.
     */
    public static AdapterRegistry start(LibraryConfig config, DiagnosticLog log, GenerationStats stats) {
        Map<String, Boolean> switches = new LinkedHashMap<>();
        for (Adapter adapter : AdapterCatalog.all()) {
            // Read once: every switch is written to the file even when its mod is not installed.
            switches.put(adapter.id(), config.adapterEnabled(adapter.id()));
        }
        AdapterRegistry registry = new AdapterRegistry(log, stats);
        registry.load(AdapterCatalog.all(), new ForgeEnvironment(switches::get));
        current = registry;
        return registry;
    }

    void load(List<Adapter> catalog, AdapterActivation.Environment env) {
        this.env = env;
        for (Adapter adapter : catalog) {
            adapters.add(adapter);
            decided.put(adapter.id(), AdapterActivation.atStartup(adapter, env));
        }
    }

    /**
     * Confirms, for each adapter that may be on, that its hooks fit the installed build of its
     * mod, starts the event handlers of the adapters that need them, and logs one line per
     * adapter. Called once, at post-initialization, before any world loads.
     */
    public void confirmHooks() {
        confirmHooks(AdapterRegistry::unfitInGame);
    }

    void confirmHooks(HookConfirmer confirmer) {
        for (Adapter adapter : adapters) {
            String state = decided.get(adapter.id());
            if (AdapterActivation.on(state)) {
                String unfit;
                try {
                    unfit = confirmer.unfit(adapter);
                } catch (RuntimeException | LinkageError e) {
                    // Never stop the game from loading: a hook that cannot be checked counts as not attached.
                    unfit = "check failed: " + e;
                }
                state = AdapterActivation.afterHookCheck(state, unfit);
            }
            if (AdapterActivation.on(state) && adapter.startEvents() != null) {
                try {
                    adapter.startEvents().run();
                } catch (RuntimeException | LinkageError e) {
                    // Never stop the game from loading: the adapter stays off and says why.
                    state = AdapterActivation.failed(e);
                }
            }
            states.put(adapter.id(), state);
            String line = "Adapter " + adapter.id() + " (" + adapter.mod() + "): " + state;
            if (!AdapterActivation.warns(state)) {
                log.adapterStatus(line);
                continue;
            }
            line += "; installed jar SHA-256 " + VerifiedBuilds.sha256(env.targetSource(adapter.targetModId()));
            if (AdapterActivation.on(state)) {
                log.adapterWarning(line + "; every hook attached, but the library was not tested with this build");
            } else {
                log.adapterWarning(line + "; " + adapter.mod() + " continues unchanged");
            }
        }
    }

    /** The checks in the running game: the adapter's Mixins, then the members its hook classes use. */
    @Nullable
    private static String unfitInGame(Adapter adapter) {
        return unfit(adapter, AdapterRegistry.class.getClassLoader());
    }

    /** {@link #unfitInGame} with a given class loader. */
    @Nullable
    static String unfit(Adapter adapter, ClassLoader loader) {
        if (adapter.mixinConfig() != null) {
            String mixins = HookCheck.confirmMixins(adapter.mixinConfig(), loader);
            if (mixins != null) {
                return mixins;
            }
        }
        return HookCheck.missingReference(adapter.hookClasses(), name -> HookCheck.bytes(loader, name));
    }

    /** True when the adapter's hooks should act in this start. */
    public static boolean active(String adapter) {
        AdapterRegistry r = current;
        return r != null && AdapterActivation.on(r.states.get(adapter));
    }

    /**
     * Called first inside the hook's guard; throws when the developer switch names this adapter,
     * so the error path can be tested on a real build.
     */
    static void checkDeveloperFailure(String adapter) {
        if (adapter.equals(System.getProperty(FAIL_PROPERTY))) {
            throw new IllegalStateException("forced failure of adapter " + adapter + " by -D" + FAIL_PROPERTY);
        }
    }

    /** A gate decision a hook received; counted and logged only when this call made it. */
    static void decided(String adapter, String key, ExternalStructureGate.Result result) {
        AdapterRegistry r = current;
        if (r == null || !result.first) {
            return;
        }
        if (result.decision == ExternalStructureGate.Decision.CANCEL) {
            r.stats.adapterCancelled();
        } else {
            r.stats.adapterRecorded();
        }
        r.log.externalDecision(adapter, key, result.decision == ExternalStructureGate.Decision.CANCEL
                ? "cancelled" + (result.met == null ? "" : ", it would meet " + result.met) : "recorded");
    }

    /** A recorded external structure's envelope replaced by what it built. */
    static void replaced(String adapter, String key) {
        AdapterRegistry r = current;
        if (r != null) {
            r.log.externalDecision(adapter, key, "envelope replaced by what was built");
        }
    }

    /**
     * An error in a hook: the adapter turns off for the rest of this start, with one WARN line
     * that names what the hook was handling and keeps the stack trace.
     *
     * @param input what the hook was handling, such as the structure and its position
     */
    static void failed(String adapter, String input, Throwable cause) {
        AdapterRegistry r = current;
        if (r == null) {
            return;
        }
        String state = r.states.get(adapter);
        // Only the first error of an active adapter changes its state and is logged.
        if (!AdapterActivation.on(state) || !r.states.replace(adapter, state, AdapterActivation.failed(cause))) {
            return;
        }
        r.log.adapterFailure("Adapter " + adapter + " turned off until the next start after an error with " + input + "; its mod continues unchanged", cause);
    }

    @Override
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (Adapter a : adapters) {
            String state = states.get(a.id());
            rows.add(new Row(a.id(), a.mod(), state != null ? state : "not checked yet", a.libraryFirst(), a.externalFirst(), a.limits()));
        }
        return rows;
    }

    /** Makes this registry the one hooks report to; for tests only. */
    void makeCurrentForTests() {
        current = this;
    }

    /** Leaves no registry for hooks to report to; for tests only. */
    static void clearCurrentForTests() {
        current = null;
    }
}
