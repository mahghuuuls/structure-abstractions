package com.mahghuuuls.structureabstractions.diagnostics;

import java.util.EnumMap;
import java.util.Map;

import com.mahghuuuls.structureabstractions.api.RejectionReason;

/**
 * Counters and timings of the library's generation work since the server started. Server
 * thread only. Counting never decides anything; it only reports what happened.
 */
public final class GenerationStats {

    private long eligibleChunks;
    private long candidates;
    private long approvals;
    private long completions;
    private final Map<RejectionReason, Long> rejections = new EnumMap<>(RejectionReason.class);
    private long checkNanos;
    private long worstCheckNanos;
    private long buildNanos;
    private long worstBuildNanos;

    /** Sets every counter and timing back to zero, at the start of a server run. */
    public void reset() {
        eligibleChunks = 0;
        candidates = 0;
        approvals = 0;
        completions = 0;
        rejections.clear();
        checkNanos = 0;
        worstCheckNanos = 0;
        buildNanos = 0;
        worstBuildNanos = 0;
    }

    /** A chunk and enabled structure type pair considered for a candidate. */
    public void eligibleChunk() {
        eligibleChunks++;
    }

    /** A chunk and structure type pair whose chance roll gave a candidate. */
    public void candidate() {
        candidates++;
    }

    public void approved() {
        approvals++;
    }

    public void completed() {
        completions++;
    }

    public void rejected(RejectionReason reason) {
        rejections.merge(reason, 1L, Long::sum);
    }

    /** Time spent deciding one candidate, approved or not. */
    public void checkTime(long nanos) {
        checkNanos += nanos;
        worstCheckNanos = Math.max(worstCheckNanos, nanos);
    }

    /** Time spent building one placement. */
    public void buildTime(long nanos) {
        buildNanos += nanos;
        worstBuildNanos = Math.max(worstBuildNanos, nanos);
    }

    public long eligibleChunks() {
        return eligibleChunks;
    }

    public long candidates() {
        return candidates;
    }

    public long approvals() {
        return approvals;
    }

    public long completions() {
        return completions;
    }

    public long rejections(RejectionReason reason) {
        return rejections.getOrDefault(reason, 0L);
    }

    public long totalRejections() {
        long total = 0;
        for (long n : rejections.values()) {
            total += n;
        }
        return total;
    }

    public long checkNanos() {
        return checkNanos;
    }

    public long worstCheckNanos() {
        return worstCheckNanos;
    }

    public long buildNanos() {
        return buildNanos;
    }

    public long worstBuildNanos() {
        return worstBuildNanos;
    }
}
