package com.mahghuuuls.structureabstractions.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.PlacementAnswer;
import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;

import net.minecraft.util.ResourceLocation;

class DiagnosticLogTest {

    private final List<String> lines = new ArrayList<>();

    private DiagnosticLog log(boolean detailed) {
        return new DiagnosticLog(new DiagnosticLog.Sink() {
            @Override
            public void info(String message) {
                lines.add("INFO " + message);
            }

            @Override
            public void warn(String message) {
                lines.add("WARN " + message);
            }

            @Override
            public void error(String message, Throwable cause) {
                lines.add("ERROR " + message + (cause == null ? "" : " / " + cause.getMessage()));
            }
        }, detailed);
    }

    @Test
    void candidatesAreSilentUnlessDetailedLoggingIsOn() {
        DiagnosticLog log = log(false);
        ResourceLocation ruin = new ResourceLocation("test:ruin");
        ResourceLocation a = new ResourceLocation("test:a");
        log.candidateRejected(1, 2, ruin, a, "0 (north)", 24, 40, RejectionReason.LIQUID);
        log.candidateApproved(1, 2, ruin, a, "0 (north)", 24, 40, 7);
        assertTrue(lines.isEmpty());
        log.setDetailed(true);
        log.candidateRejected(1, 2, ruin, a, "0 (north)", 24, 40, RejectionReason.OLD_TERRAIN);
        log.candidateApproved(3, 4, ruin, new ResourceLocation("test:b"), "90 (east)", 56, 72, 7);
        log.candidateRejected(5, 6, ruin, null, null, 0, 0, RejectionReason.INVALID);
        assertEquals("INFO candidate chunk 1,2 type test:ruin template test:a rotation 0 (north) anchor 24,40 rejected: old terrain", lines.get(0));
        assertEquals("INFO candidate chunk 3,4 type test:ruin template test:b rotation 90 (east) anchor 56,72 approved: placement #7", lines.get(1));
        assertEquals("INFO candidate chunk 5,6 type test:ruin choices not drawn rejected: invalid", lines.get(2));
    }

    @Test
    void aCutTreeSearchStoppedAtItsBoundIsAlwaysLogged() {
        DiagnosticLog log = log(false);
        ResourceLocation ruin = new ResourceLocation("test:ruin");
        log.treesCut(1, ruin, 2, 3, 0, 1, 1, 0, false);
        assertTrue(lines.isEmpty(), "what was cut is detailed logging only");
        log.treesCut(1, ruin, 0, 0, 0, 0, 0, 0, true);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).startsWith("WARN Placement #1 of test:ruin: the search for cut trees stopped at its bound"), lines.get(0));
        log.setDetailed(true);
        log.treesCut(2, ruin, 0, 0, 0, 0, 0, 0, false);
        assertEquals(1, lines.size(), "nothing cut, nothing logged");
        log.treesCut(2, ruin, 2, 3, 0, 1, 1, 0, false);
        assertTrue(lines.get(1).startsWith("INFO Placement #2 of test:ruin cut trees: 2 log or huge mushroom block(s) and 3 leaf block(s) removed"),
                lines.get(1));
    }

    @Test
    void aGenerationFailureIsLoggedOncePerTypeUntilReset() {
        DiagnosticLog log = log(false);
        ResourceLocation ruin = new ResourceLocation("test:ruin");
        log.generationFailure(ruin, new IllegalStateException("boom"));
        log.generationFailure(ruin, new IllegalStateException("again"));
        log.generationFailure(new ResourceLocation("test:other"), new IllegalStateException("other"));
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("ERROR Structure type test:ruin failed") && lines.get(0).endsWith("/ boom"));
        log.reset();
        log.generationFailure(ruin, new IllegalStateException("next run"));
        assertEquals(3, lines.size());
    }

    @Test
    void levelsFollowThePolicy() {
        DiagnosticLog log = log(false);
        log.startup("types loaded");
        log.failure("type disabled");
        log.unreadableRecords(-1, "damaged");
        log.commandReply("structureabstractions stats", "eligible chunks 0");
        log.refusedRegistration("Structure type test:ruin is already registered");
        assertEquals("INFO types loaded", lines.get(0));
        assertEquals("WARN type disabled", lines.get(1));
        assertTrue(lines.get(2).startsWith("ERROR Structure placement is off in dimension -1"));
        assertEquals("INFO [/structureabstractions stats] eligible chunks 0", lines.get(3));
        assertEquals("ERROR Structure type test:ruin is already registered", lines.get(4), "a refused registration stays an error");
    }

    @Test
    void eachRequestIsOneLineAndNotReadyOnlyWhenDetailed() {
        DiagnosticLog log = log(false);
        PlacementAnswer later = PlacementAnswer.notReady(new RequiredChunks(0, 0, 2, 3), "some chunks are not loaded");
        log.request("mymod:house", "test:ruin", 0, 5, 6, "90 (east)", later);
        assertTrue(lines.isEmpty(), "a mod can ask again every tick while the land generates");
        log.request("mymod:house", "test:ruin", 0, 5, 6, "90 (east)", PlacementAnswer.rejected(RejectionReason.LIQUID, "liquid (water at 7 62 8)"));
        assertEquals(java.util.Collections.singletonList("INFO Placement request mymod:house for test:ruin in dimension 0 at anchor 5 6 rotation 90 (east):"
                + " rejected: liquid (water at 7 62 8)"), lines);
        log.setDetailed(true);
        log.request("mymod:house", "test:ruin", 0, 5, 6, "90 (east)", later);
        assertTrue(lines.get(1).contains("mymod:house") && lines.get(1).contains("not ready"), lines.get(1));
    }

    @Test
    void unresolvedRequestsAreNamedUpToALimit() {
        DiagnosticLog log = log(false);
        log.unresolvedRequests(0, java.util.Arrays.asList("#1 (key a)", "#2 (key b)"));
        assertTrue(lines.get(0).startsWith("WARN 2 requested placement(s) in dimension 0 are unresolved"), lines.get(0));
        assertTrue(lines.get(0).contains(": #1 (key a), #2 (key b). "), lines.get(0));
        log.unresolvedRequests(0, java.util.Collections.nCopies(13, "#1 (key a)"));
        assertTrue(lines.get(1).contains("#1 (key a) and 3 more. "), lines.get(1));
    }

    @Test
    void markerHandoffsAreLoggedOnlyWhenDetailedAndSuspensionsAlways() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
            @Override
            public void info(String message) {
                lines.add("INFO " + message);
            }

            @Override
            public void warn(String message) {
                lines.add("WARN " + message);
            }

            @Override
            public void error(String message, Throwable cause) {
                lines.add("ERROR " + message);
            }
        }, false);
        net.minecraft.util.ResourceLocation ruin = new net.minecraft.util.ResourceLocation("test:ruin");
        log.markerHandedOff(3, ruin, "loot", 1, 2, 3);
        org.junit.jupiter.api.Assertions.assertTrue(lines.isEmpty());
        log.setDetailed(true);
        log.markerHandedOff(3, ruin, "loot", 1, 2, 3);
        log.placementSuspended(3, ruin, 0, 64, 0, "access obstructed", "stone at 1 65 0");
        org.junit.jupiter.api.Assertions.assertEquals("INFO placement #3 of test:ruin handed marker loot at 1 2 3 to its handler", lines.get(0));
        org.junit.jupiter.api.Assertions.assertTrue(lines.get(1).startsWith("WARN Generation failure: placement #3 of test:ruin at anchor 0 64 0 is"
                + " suspended (access obstructed): stone at 1 65 0."), lines.get(1));
        log.markerFailed(3, ruin, "loot", new IllegalStateException("broken"));
        log.markerFailed(4, ruin, "loot", new IllegalStateException("broken"));
        org.junit.jupiter.api.Assertions.assertEquals(3, lines.size(), "a failing handler is logged once per type per server run");
        org.junit.jupiter.api.Assertions.assertTrue(lines.get(2).startsWith("ERROR The handler of marker loot of placement #3 of test:ruin failed"));
        log.reset();
        log.markerFailed(5, ruin, "loot", new IllegalStateException("broken"));
        org.junit.jupiter.api.Assertions.assertEquals(4, lines.size(), "and again in the next server run");
    }
}
