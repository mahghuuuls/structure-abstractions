package com.mahghuuuls.structureabstractions.diagnostics;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.mahghuuuls.structureabstractions.api.RejectionReason;

/**
 * Counters and timings of the library's generation work since the server started. Server
 * thread only. Counting never decides anything; it only reports what happened.
 * <p>
 * Scope rule for approvals = completed + suspended + unfinished: completions and suspensions
 * count only placements approved in this server run. A placement approved in an earlier run
 * that completes or is suspended now (recovery, a pause point across a restart) is counted
 * apart, in {@link #earlierRunPlacementsFinished()}.
 */
public final class GenerationStats {

    private long eligibleChunks;
    private long candidates;
    private long approvals;
    private long completions;
    private long suspensions;
    private long markersHandedOff;
    private long adapterCancellations;
    private long adapterRecords;
    private long clashReports;
    private long earlierRunPlacementsFinished;
    /** The placements approved in this server run, by dimension, so their present state can be looked up. */
    private final Map<Integer, Set<Long>> approvedThisRun = new HashMap<>();
    private final Map<RejectionReason, Long> rejections = new EnumMap<>(RejectionReason.class);
    private long checkNanos;
    private long worstCheckNanos;
    private long buildNanos;
    private long worstBuildNanos;
    private long previews;
    private long previewFailures;
    private long previewNanos;
    private long worstPreviewNanos;

    /** Sets every counter and timing back to zero, at the start of a server run. */
    public void reset() {
        eligibleChunks = 0;
        candidates = 0;
        approvals = 0;
        completions = 0;
        suspensions = 0;
        markersHandedOff = 0;
        adapterCancellations = 0;
        adapterRecords = 0;
        clashReports = 0;
        earlierRunPlacementsFinished = 0;
        rejections.clear();
        approvedThisRun.clear();
        checkNanos = 0;
        worstCheckNanos = 0;
        buildNanos = 0;
        worstBuildNanos = 0;
        previews = 0;
        previewFailures = 0;
        previewNanos = 0;
        worstPreviewNanos = 0;
    }

    /** A chunk and enabled structure type pair considered for a candidate. */
    public void eligibleChunk() {
        eligibleChunks++;
    }

    /** A chunk and structure type pair whose chance roll gave a candidate. */
    public void candidate() {
        candidates++;
    }

    /** A placement approved by world generation in this server run. */
    public void approved(int dimension, long placementId) {
        approvals++;
        approvedThisRun.computeIfAbsent(dimension, d -> new LinkedHashSet<>()).add(placementId);
    }

    /** The placements approved in this server run, by dimension. */
    public Map<Integer, Set<Long>> approvedThisRun() {
        return Collections.unmodifiableMap(approvedThisRun);
    }

    /** A placement whose construction completed. */
    public void completed(int dimension, long placementId) {
        if (approvedThisRun(dimension, placementId)) {
            completions++;
        } else {
            earlierRunPlacementsFinished++;
        }
    }

    /** An approved placement whose construction stopped and was suspended. */
    public void suspended(int dimension, long placementId) {
        if (approvedThisRun(dimension, placementId)) {
            suspensions++;
        } else {
            earlierRunPlacementsFinished++;
        }
    }

    /** Whether the placement was approved in this server run, so its outcome counts in this run's totals. */
    public boolean approvedThisRun(int dimension, long placementId) {
        Set<Long> ids = approvedThisRun.get(dimension);
        return ids != null && ids.contains(placementId);
    }

    /** Placements approved in an earlier server run that completed or were suspended in this one. */
    public long earlierRunPlacementsFinished() {
        return earlierRunPlacementsFinished;
    }

    /** An external structure an adapter cancelled (library-first). */
    public void adapterCancelled() {
        adapterCancellations++;
    }

    /** An external structure's envelope an adapter recorded (external-first). */
    public void adapterRecorded() {
        adapterRecords++;
    }

    /** A clash report about a finished library structure. */
    public void clashReported() {
        clashReports++;
    }

    public void rejected(RejectionReason reason) {
        rejections.merge(reason, 1L, Long::sum);
    }

    /** Time spent deciding one candidate, approved or not. */
    public void checkTime(long nanos) {
        checkNanos += nanos;
        worstCheckNanos = Math.max(worstCheckNanos, nanos);
    }

    /** One chunk previewed by the terrain preview, with the time it took. */
    public synchronized void previewed(long nanos) {
        previews++;
        previewNanos += nanos;
        worstPreviewNanos = Math.max(worstPreviewNanos, nanos);
    }

    /** A preview the chunk generator could not make. */
    public synchronized void previewFailed() {
        previewFailures++;
    }

    public synchronized long previews() {
        return previews;
    }

    public synchronized long previewFailures() {
        return previewFailures;
    }

    public synchronized long previewNanos() {
        return previewNanos;
    }

    public synchronized long worstPreviewNanos() {
        return worstPreviewNanos;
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

    public long suspensions() {
        return suspensions;
    }

    /** A marker of a generated placement handed to its handler. */
    public void markerHandedOff() {
        markersHandedOff++;
    }

    public long markersHandedOff() {
        return markersHandedOff;
    }

    public long adapterCancellations() {
        return adapterCancellations;
    }

    public long adapterRecords() {
        return adapterRecords;
    }

    public long clashReports() {
        return clashReports;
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
