package com.mahghuuuls.structureabstractions.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;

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
}
