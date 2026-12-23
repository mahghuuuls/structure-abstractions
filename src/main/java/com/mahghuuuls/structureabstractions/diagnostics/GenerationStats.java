package com.mahghuuuls.structureabstractions.diagnostics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

import net.minecraft.util.ResourceLocation;

/**
 * Counters and timings of the library's generation work since the server started. Server
 * thread only. Counting never decides anything; it only reports what happened.
 * <p>
 * Scope rule for approvals = completed + suspended + unfinished: each placement's first outcome
 * in this server run, completed or suspended, is counted once, and a later outcome of the same
 * placement (after an operator's retry, for example) is not. Completions and suspensions count
 * only placements approved in this server run. A placement approved in an earlier run that
 * completes or is suspended now (recovery, a pause point across a restart, an operator's retry)
 * is counted apart, in {@link #earlierRunPlacementsFinished()}. Unfinished placements are read
 * from the records, among {@link #openApprovals()}. Markers handed off count every hand-off of a
 * placement that is not a test; check, build and part times count world generation, with the
 * recovery of an interrupted build at load, and not an operator's retry.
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
    /** The placements whose first outcome in this run, completed or suspended, is counted, by dimension. */
    private final Map<Integer, Set<Long>> outcomes = new HashMap<>();
    /** The placements approved in an earlier run that completed or were suspended in this one. */
    private long earlierRunFinished;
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
    /** Populations started and not finished yet: more than none while a population runs inside another. */
    private int openPopulations;
    private long nestedPreviews;
    private long partsBuilt;
    private long partNanos;
    private long worstPartNanos;
    private long handoffsQueued;
    private long featuresDenied;
    /** Dungeons, fossils and gravel veins denied near underground, sky and island placements, by feature. */
    private final Map<String, Long> decorationDenied = new TreeMap<>();
    /** Parts written by placement mode: how many, their time and the longest. */
    private final Map<StructureTypeSpec.PlacementMode, long[]> partsByMode = new EnumMap<>(StructureTypeSpec.PlacementMode.class);
    /** Large candidates by the deepest foundation they would need, in the buckets of {@link #FOUNDATION_BUCKETS}. */
    private final long[] foundationNeeded = new long[FOUNDATION_BUCKETS.length + 1];

    /** Upper bounds of the foundation-depth buckets, in blocks; the last bucket is deeper than all of them or without ground. */
    private static final int[] FOUNDATION_BUCKETS = {0, 2, 4, 6, 8, 16, 32};

    /** The decisions of each structure type that reached the site rules. */
    private final Map<ResourceLocation, SiteDecisions> siteDecisions = new LinkedHashMap<>();

    /** The decisions of one type that got as far as reading its site. */
    private static final class SiteDecisions {
        /** As many of the latest times as the median is taken from. */
        private static final int KEPT = 1000;

        private long count;
        private long approved;
        private long worstNanos;
        private final long[] latest = new long[KEPT];

        void add(boolean fits, long nanos) {
            latest[(int) (count % KEPT)] = nanos;
            count++;
            approved += fits ? 1 : 0;
            worstNanos = Math.max(worstNanos, nanos);
        }

        long medianNanos() {
            long[] times = Arrays.copyOf(latest, (int) Math.min(count, KEPT));
            Arrays.sort(times);
            return times[times.length / 2];
        }
    }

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
        outcomes.clear();
        earlierRunFinished = 0;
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
        openPopulations = 0;
        nestedPreviews = 0;
        partsBuilt = 0;
        partNanos = 0;
        worstPartNanos = 0;
        handoffsQueued = 0;
        featuresDenied = 0;
        decorationDenied.clear();
        partsByMode.clear();
        siteDecisions.clear();
        Arrays.fill(foundationNeeded, 0);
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

    /** A placement whose construction completed; counted only when it is the placement's first outcome in this run. */
    public void completed(int dimension, long placementId) {
        if (!firstOutcome(dimension, placementId)) {
            return;
        }
        if (approvedThisRun(dimension, placementId)) {
            completions++;
        } else {
            earlierRunFinished++;
        }
    }

    /** An approved placement whose construction stopped and was suspended; counted only when it is its first outcome in this run. */
    public void suspended(int dimension, long placementId) {
        if (!firstOutcome(dimension, placementId)) {
            return;
        }
        if (approvedThisRun(dimension, placementId)) {
            suspensions++;
        } else {
            earlierRunFinished++;
        }
    }

    private boolean firstOutcome(int dimension, long placementId) {
        return outcomes.computeIfAbsent(dimension, d -> new HashSet<>()).add(placementId);
    }

    /**
     * The placements approved in this server run whose outcome, completed or suspended, is not
     * counted yet, by dimension: the records say which of them are still unfinished.
     */
    public Map<Integer, Set<Long>> openApprovals() {
        Map<Integer, Set<Long>> open = new HashMap<>();
        for (Map.Entry<Integer, Set<Long>> e : approvedThisRun.entrySet()) {
            Set<Long> ids = new LinkedHashSet<>();
            for (long id : e.getValue()) {
                if (!outcomeCounted(e.getKey(), id)) {
                    ids.add(id);
                }
            }
            open.put(e.getKey(), ids);
        }
        return open;
    }

    /** Whether the placement's outcome, completed or suspended, is counted in this run already. */
    public boolean outcomeCounted(int dimension, long placementId) {
        Set<Long> ids = outcomes.get(dimension);
        return ids != null && ids.contains(placementId);
    }

    /** Whether the placement was approved in this server run, so its outcome counts in this run's totals. */
    private boolean approvedThisRun(int dimension, long placementId) {
        Set<Long> ids = approvedThisRun.get(dimension);
        return ids != null && ids.contains(placementId);
    }

    /** Placements approved in an earlier server run that completed or were suspended in this one, each counted once. */
    public long earlierRunPlacementsFinished() {
        return earlierRunFinished;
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

    /**
     * A decided candidate that no rule refused before its site was read, with the time of the whole
     * decision. The refusals before that cost almost nothing and would hide what a site costs.
     */
    public void siteDecided(ResourceLocation type, boolean approved, long nanos) {
        siteDecisions.computeIfAbsent(type, t -> new SiteDecisions()).add(approved, nanos);
    }

    /** One line for each structure type with a decision that reached its site: how many, how many approved, the median and worst time. */
    public List<String> siteDecisionsReport() {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<ResourceLocation, SiteDecisions> e : siteDecisions.entrySet()) {
            SiteDecisions d = e.getValue();
            lines.add(String.format("%s: %d decisions read the site, %d approved, median %.3f ms%s, worst %.3f ms", e.getKey(), d.count, d.approved,
                    d.medianNanos() / 1e6, d.count > SiteDecisions.KEPT ? " (of the last " + SiteDecisions.KEPT + ")" : "", d.worstNanos / 1e6));
        }
        return lines;
    }

    /** One chunk previewed by the terrain preview, with the time it took. */
    public synchronized void previewed(long nanos) {
        previews++;
        if (openPopulations > 0) {
            nestedPreviews++;
        }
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

    /** The number of chunks whose population runs now, over all dimensions. */
    public synchronized void populationsRunning(int count) {
        openPopulations = count;
    }

    /**
     * Previews made while a chunk's own population was still running around the call: a
     * population that made a neighbour generate and populate inside it.
     */
    public synchronized long nestedPreviews() {
        return nestedPreviews;
    }

    /** One part of a placement written, with the time it took. */
    public void partBuilt(StructureTypeSpec.PlacementMode mode, long nanos) {
        long[] sums = partsByMode.computeIfAbsent(mode, m -> new long[3]);
        sums[0]++;
        sums[1] += nanos;
        sums[2] = Math.max(sums[2], nanos);
        partsBuilt++;
        partNanos += nanos;
        worstPartNanos = Math.max(worstPartNanos, nanos);
    }

    /** The parts written, by placement mode, with their total and longest time, or "none". */
    public String partsByModeReport() {
        if (partsByMode.isEmpty()) {
            return "none";
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<StructureTypeSpec.PlacementMode, long[]> e : partsByMode.entrySet()) {
            long[] sums = e.getValue();
            text.append(text.length() == 0 ? "" : ", ").append(String.format("%s %d (%.1f ms total, worst %.3f ms)",
                    e.getKey().name().toLowerCase(java.util.Locale.ROOT), sums[0], sums[1] / 1e6, sums[2] / 1e6));
        }
        return text.toString();
    }

    public long partsBuilt() {
        return partsBuilt;
    }

    public long partNanos() {
        return partNanos;
    }

    public long worstPartNanos() {
        return worstPartNanos;
    }

    /** A marker of a completed placement queued until its chunk loads. */
    public void handoffQueued() {
        handoffsQueued++;
    }

    public long handoffsQueued() {
        return handoffsQueued;
    }

    /** A chunk's lake or spring denied near a placement built in parts, underground ones included. */
    public void featureDenied() {
        featuresDenied++;
    }

    public long featuresDenied() {
        return featuresDenied;
    }

    /**
     * A chunk's dungeons, fossil or gravel veins denied near an underground or sky placement: one event
     * per chunk and feature, whatever number of them the chunk would have made.
     */
    public void decorationDenied(String feature) {
        decorationDenied.merge(feature, 1L, Long::sum);
    }

    /** The features denied near underground, sky and island placements, by feature, or "none". */
    public String decorationDeniedReport() {
        if (decorationDenied.isEmpty()) {
            return "none";
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Long> e : decorationDenied.entrySet()) {
            text.append(text.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
        }
        return text.toString();
    }

    /**
     * A large candidate that reached the foundation check, by the deepest gap under its floor;
     * {@code -1} when a column has no ground within the type's foundation depth.
     */
    public void foundationNeeded(int deepest) {
        int i = 0;
        while (deepest >= 0 && i < FOUNDATION_BUCKETS.length && deepest > FOUNDATION_BUCKETS[i]) {
            i++;
        }
        foundationNeeded[deepest < 0 ? FOUNDATION_BUCKETS.length : i]++;
    }

    /** The foundation-depth counts as text, such as {@code 0: 3, 1-2: 5, ..., deeper: 1}. */
    public String foundationReport() {
        StringBuilder out = new StringBuilder();
        int low = 0;
        for (int i = 0; i < FOUNDATION_BUCKETS.length; i++) {
            int high = FOUNDATION_BUCKETS[i];
            out.append(low == high ? String.valueOf(high) : low + "-" + high).append(": ").append(foundationNeeded[i]).append(", ");
            low = high + 1;
        }
        return out.append("deeper than the type allows: ").append(foundationNeeded[FOUNDATION_BUCKETS.length]).toString();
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
