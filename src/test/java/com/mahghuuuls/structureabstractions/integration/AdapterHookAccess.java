package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;

import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;

/** Lets the test of one mod's hooks run with its adapter on. */
public final class AdapterHookAccess {

    private AdapterHookAccess() {
    }

    public static void activate(String id) {
        try {
            File jar = File.createTempFile("adapter", ".jar");
            jar.deleteOnExit();
            Adapter a = new Adapter(id, id, id, "mixins.test.json", "Prevent", "Avoid", "none", VerifiedBuilds.sha256(jar));
            AdapterActivation.Environment env = new AdapterActivation.Environment() {
                @Override
                public File targetSource(String modId) {
                    return jar;
                }

                @Override
                public boolean switchedOn(String adapter) {
                    return true;
                }
            };
            AdapterActivation.atLateLoad(a, env);
            AdapterRegistry registry = new AdapterRegistry(new DiagnosticLog(new DiagnosticLog.Sink() {
                @Override
                public void info(String message) {
                }

                @Override
                public void warn(String message) {
                }

                @Override
                public void error(String message, Throwable cause) {
                }

                @Override
                public void warn(String message, Throwable cause) {
                }
            }, false), new GenerationStats());
            registry.load(Collections.singletonList(a), env);
            registry.confirmHooks(adapter -> null);
            registry.makeCurrentForTests();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void clear() {
        AdapterActivation.clearForTests();
        AdapterRegistry.clearCurrentForTests();
    }
}
