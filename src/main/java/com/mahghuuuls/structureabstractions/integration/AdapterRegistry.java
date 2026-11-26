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
 * logs one INFO line per adapter: active, or off with the reason (REQ-060). Adapter hooks reach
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
    private final Map<String, String> states = new LinkedHashMap<>();
    private final List<Adapter> adapters = new ArrayList<>();

    AdapterRegistry(DiagnosticLog log, GenerationStats stats) {
        this.log = log;
        this.stats = stats;
    }

    /**
     * Works out every adapter's state, writes the adapter switches to the config file, logs one
     * line per adapter and makes this registry the one the hooks report to.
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
        for (Adapter adapter : catalog) {
            adapters.add(adapter);
            String state = AdapterActivation.atStartup(adapter, env);
            if (AdapterActivation.ACTIVE.equals(state) && adapter.startEvents() != null) {
                try {
                    adapter.startEvents().run();
                } catch (RuntimeException | LinkageError e) {
                    // Never stop the game from loading: the adapter stays off and says why.
                    state = "off: failed: " + e;
                }
            }
            states.put(adapter.id(), state);
            String line = "Adapter " + adapter.id() + " (" + adapter.mod() + "): " + state;
            if (AdapterActivation.UNVERIFIED.equals(state)) {
                File source = env.targetSource(adapter.targetModId());
                line += "; installed jar SHA-256 " + VerifiedBuilds.sha256(source);
            }
            log.adapterStatus(line);
        }
    }

    /** True when the adapter's hooks should act in this start. */
    public static boolean active(String adapter) {
        AdapterRegistry r = current;
        return r != null && AdapterActivation.ACTIVE.equals(r.states.get(adapter));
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
        r.log.externalDecision(adapter, key, result.decision == ExternalStructureGate.Decision.CANCEL ? "cancelled" : "recorded");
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
        synchronized (r) {
            if (!AdapterActivation.ACTIVE.equals(r.states.get(adapter))) {
                return;
            }
            r.states.put(adapter, "off: failed: " + cause);
        }
        r.log.adapterFailure("Adapter " + adapter + " turned off until the next start after an error with " + input + "; its mod continues unchanged", cause);
    }

    @Override
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (Adapter a : adapters) {
            rows.add(new Row(a.id(), a.mod(), states.get(a.id()), a.libraryFirst(), a.externalFirst(), a.limits()));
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
