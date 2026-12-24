package com.mahghuuuls.structureabstractions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.integration.biomesoplenty.BiomesOPlentyHooks;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

/** The steps every adapter hook takes, with a stand-in for the gate. */
class AdapterHookTest {

    @TempDir
    Path dir;

    private final List<String> warn = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final GenerationStats stats = new GenerationStats();
    private final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
            warn.add(message);
        }

        @Override
        public void error(String message, Throwable cause) {
            warn.add(message);
        }

        @Override
        public void warn(String message, Throwable cause) {
            warn.add(message);
        }
    }, false);
    private final AdapterHook.Request request = new AdapterHook.Request("site@1,64,2", Box.between(0, 0, 0, 4, 4, 4),
            Collections.singletonList(Box.between(1, 0, 1, 2, 1, 2)));

    @BeforeEach
    void activeTestAdapter() throws IOException {
        Path p = dir.resolve("good.jar");
        Files.write(p, "good".getBytes(StandardCharsets.UTF_8));
        File jar = p.toFile();
        Adapter a = new Adapter("test", "Test Mod", "testmod", "mixins.test.json", "Prevent", "Avoid", "none", VerifiedBuilds.sha256(jar));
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
        AdapterRegistry registry = new AdapterRegistry(log, stats);
        registry.load(Collections.singletonList(a), env);
        registry.confirmHooks(adapter -> null);
        registry.makeCurrentForTests();
    }

    @AfterEach
    void forget() {
        AdapterActivation.clearForTests();
        AdapterRegistry.clearCurrentForTests();
        System.clearProperty(AdapterRegistry.FAIL_PROPERTY);
    }

    private AdapterHook.Decider answering(ExternalStructureGate.Decision decision) {
        return (call, adapter, key, envelope, entrances) -> {
            asked.add(adapter + " " + key + " " + envelope + " " + entrances);
            return result(decision, true);
        };
    }

    @Test
    void aCancelDecisionCancelsAndIsCounted() {
        assertTrue(AdapterHook.cancel("test", () -> "camp", () -> request, () -> answering(ExternalStructureGate.Decision.CANCEL)));
        assertEquals(Collections.singletonList("test site@1,64,2 [0,0,0 -> 4,4,4] [[1,0,1 -> 2,1,2]]"), asked);
        assertEquals(1, stats.adapterCancellations());
    }

    @Test
    void aCheckOnlyRequestIsOnlyCheckedAndNeverRecordedOrReplaced() {
        List<AdapterHook.Call> calls = new ArrayList<>();
        AdapterHook.Request tree = AdapterHook.Request.checkOnly("tree@1,64,2", Box.between(0, 0, 0, 4, 4, 4));
        assertTrue(AdapterHook.run("test", () -> "tree", () -> tree, AdapterHook.Call.DECIDE, () -> (call, adapter, key, envelope, entrances) -> {
            calls.add(call);
            return result(ExternalStructureGate.Decision.CANCEL, true);
        }), "a clash cancels it");
        assertFalse(AdapterHook.run("test", () -> "tree", () -> tree, AdapterHook.Call.RECORD, () -> (call, adapter, key, envelope, entrances) -> {
            calls.add(call);
            return result(ExternalStructureGate.Decision.PROCEED, true);
        }), "it is never recorded");
        assertFalse(AdapterHook.run("test", () -> "tree", () -> tree, AdapterHook.Call.REPLACE, () -> (call, adapter, key, envelope, entrances) -> {
            calls.add(call);
            return result(ExternalStructureGate.Decision.PROCEED, true);
        }), "it is never replaced");
        assertFalse(AdapterHook.run("test", () -> "camp", () -> request, AdapterHook.Call.RECORD, () -> (call, adapter, key, envelope, entrances) -> {
            calls.add(call);
            return result(ExternalStructureGate.Decision.PROCEED, true);
        }));
        assertEquals(java.util.Arrays.asList(AdapterHook.Call.CHECK, AdapterHook.Call.RECORD), calls);
        assertEquals(1, stats.adapterCancellations());
        assertEquals(1, stats.adapterRecords());
    }

    @Test
    void aReplaceAsksTheGateOnceNeverCancelsAndIsNotCountedAsADecision() {
        List<AdapterHook.Call> calls = new ArrayList<>();
        assertFalse(AdapterHook.run("test", () -> "hive", () -> request, AdapterHook.Call.REPLACE, () -> (call, adapter, key, envelope, entrances) -> {
            calls.add(call);
            asked.add(key + " " + envelope);
            return result(ExternalStructureGate.Decision.CANCEL, true);
        }), "a structure already built is never cancelled");
        assertEquals(Collections.singletonList(AdapterHook.Call.REPLACE), calls);
        assertEquals(Collections.singletonList("site@1,64,2 [0,0,0 -> 4,4,4]"), asked);
        assertEquals(0, stats.adapterCancellations());
        assertEquals(0, stats.adapterRecords());
    }

    @Test
    void aProceedDecisionLetsTheStructureGenerateAndIsCounted() {
        assertFalse(AdapterHook.cancel("test", () -> "camp", () -> request, () -> answering(ExternalStructureGate.Decision.PROCEED)));
        assertEquals(1, stats.adapterRecords());
    }

    @Test
    void nothingIsAskedForAnInactiveAdapterNoRequestOrNoReadableRecords() {
        assertFalse(AdapterHook.cancel("other", () -> "camp", () -> request, () -> answering(ExternalStructureGate.Decision.CANCEL)));
        assertFalse(AdapterHook.cancel("test", () -> "camp", () -> null, () -> answering(ExternalStructureGate.Decision.CANCEL)));
        assertFalse(AdapterHook.cancel("test", () -> "camp", () -> request, () -> null));
        assertTrue(asked.isEmpty());
        assertTrue(AdapterRegistry.active("test"));
    }

    @Test
    void anErrorTurnsTheAdapterOffAndLetsTheStructureGenerate() {
        assertFalse(AdapterHook.cancel("test", () -> "camp at 1 2 3", () -> {
            throw new IllegalStateException("no room bounds");
        }, () -> answering(ExternalStructureGate.Decision.CANCEL)));
        assertFalse(AdapterRegistry.active("test"));
        assertEquals(1, warn.size());
        assertTrue(warn.get(0).contains("camp at 1 2 3"), warn.get(0));
        assertFalse(AdapterHook.cancel("test", () -> "camp", () -> request, () -> answering(ExternalStructureGate.Decision.CANCEL)),
                "an adapter turned off asks nothing more");
        assertTrue(asked.isEmpty());
    }

    @Test
    void aWorldThatCannotBeReadTurnsTheAdapterOff() {
        assertFalse(AdapterHook.cancel(() -> {
            throw new IllegalStateException("an unknown world editor");
        }, "test", () -> "castle in chunk 1 2", () -> request));
        assertFalse(AdapterRegistry.active("test"));
        assertEquals(1, warn.size());
        assertTrue(warn.get(0).contains("castle in chunk 1 2"), warn.get(0));
    }

    @Test
    void theDeveloperSwitchFailsInsideTheGuard() {
        System.setProperty(AdapterRegistry.FAIL_PROPERTY, "test");
        assertFalse(AdapterHook.cancel("test", () -> "camp", () -> request, () -> answering(ExternalStructureGate.Decision.CANCEL)));
        assertFalse(AdapterRegistry.active("test"));
        assertTrue(asked.isEmpty());
    }

    @Test
    void aSmallFeatureStaysAwayOnlyWhereTheLibrarySaysSo() {
        assertTrue(AdapterHook.keepOut("test", () -> "springs", () -> true));
        assertFalse(AdapterHook.keepOut("test", () -> "springs", () -> false));
        assertFalse(AdapterHook.keepOut("other", () -> "springs", () -> {
            throw new AssertionError("an adapter that is off asks nothing");
        }));
        assertEquals(0, stats.adapterCancellations(), "springs are no structures");
        assertFalse(AdapterHook.keepOut("test", () -> "springs of chunk 3 4", () -> {
            throw new IllegalStateException("no records");
        }));
        assertFalse(AdapterRegistry.active("test"));
        assertTrue(warn.get(0).contains("springs of chunk 3 4"), warn.get(0));
        assertFalse(AdapterHook.keepOut("test", () -> "springs", () -> true));
    }

    @Test
    void theChunkOfALakeOrSpringIsAskedAsItIs() {
        assertFalse(AdapterHook.keepLiquidOut(null, "test", "springs", 3, 4));
        assertFalse(AdapterRegistry.active("test"), "without the library's rule the adapter protects nothing, so it is off");
        try {
            AdapterHookAccess.activate("test");
            AdapterHook.keepLiquidOutWhere((world, x, z) -> x == 3 && z == 4);
            assertTrue(AdapterHook.keepLiquidOut(null, "test", "springs", 3, 4));
            assertFalse(AdapterHook.keepLiquidOut(null, "test", "springs", 4, 3));
            AdapterHookAccess.activate("rtg");
            assertTrue(com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks.cancelSprings(null, new net.minecraft.util.math.ChunkPos(3, 4)));
            assertFalse(com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks.cancelSprings(null, new net.minecraft.util.math.ChunkPos(4, 3)));
            assertTrue(com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks.cancelPonds(null, 3, 4));
            assertFalse(com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks.cancelPonds(null, 4, 3));
            AdapterHookAccess.activate("biomesoplenty");
            assertTrue(BiomesOPlentyHooks.cancelLakes(null, new net.minecraft.util.math.BlockPos(48, 0, 64)));
            assertFalse(BiomesOPlentyHooks.cancelLakes(null, new net.minecraft.util.math.BlockPos(64, 0, 48)));
            assertFalse(BiomesOPlentyHooks.cancelLakes(null, new net.minecraft.util.math.BlockPos(47, 0, 64)));
            AdapterHook.keepLiquidOutWhere((world, x, z) -> x == -4 && z == -1);
            assertTrue(BiomesOPlentyHooks.cancelLakes(null, new net.minecraft.util.math.BlockPos(-64, 0, -16)));
        } finally {
            AdapterHook.keepLiquidOutWhere(null);
        }
    }

    @Test
    void aBlockOfTheGroundIsAskedAsItIs() {
        net.minecraft.util.math.BlockPos held = new net.minecraft.util.math.BlockPos(3, 4, 5);
        assertFalse(AdapterHook.keepGround(null, "test", held, 1));
        assertFalse(AdapterRegistry.active("test"), "without the library's rule the adapter protects nothing, so it is off");
        assertTrue(warn.get(0).contains("ground at 3 4 5"), warn.get(0));
        try {
            Box block = Box.between(3, 4, 5, 3, 4, 5);
            AdapterHook.keepGroundWhere((world, blocks) -> blocks.intersects(block));
            AdapterHookAccess.activate("test");
            assertTrue(AdapterHook.keepGround(null, "test", held, 1));
            assertFalse(AdapterHook.keepGround(null, "test", held.up(), 1));
            assertFalse(AdapterHook.keepGround(null, "test", held.down(), 4), "only the blocks below the highest are asked");
            assertTrue(AdapterHook.keepGround(null, "test", held.up(3), 4));
            assertFalse(AdapterHook.keepGround(null, "test", held.up(4), 4));
        } finally {
            AdapterHook.keepGroundWhere(null);
        }
    }

    @Test
    void theDeveloperSwitchFailsASmallFeatureToo() {
        System.setProperty(AdapterRegistry.FAIL_PROPERTY, "test");
        assertFalse(AdapterHook.keepOut("test", () -> "springs", () -> true));
        assertFalse(AdapterRegistry.active("test"));
    }

    private static ExternalStructureGate.Result result(ExternalStructureGate.Decision decision, boolean first) {
        try {
            java.lang.reflect.Constructor<ExternalStructureGate.Result> c =
                    ExternalStructureGate.Result.class.getDeclaredConstructor(ExternalStructureGate.Decision.class, boolean.class);
            c.setAccessible(true);
            return c.newInstance(decision, first);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
