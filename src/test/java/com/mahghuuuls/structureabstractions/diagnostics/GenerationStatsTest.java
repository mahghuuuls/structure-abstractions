package com.mahghuuuls.structureabstractions.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GenerationStatsTest {

    @Test
    void onlyPlacementsApprovedInThisRunCountAsCompletedOrSuspended() {
        GenerationStats stats = new GenerationStats();
        stats.approved(0, 1);
        stats.approved(0, 2);
        stats.approved(-1, 3);
        stats.completed(0, 1);
        stats.suspended(-1, 3);
        stats.completed(0, 9); // approved in an earlier run
        stats.suspended(-1, 2); // id 2 was approved in dimension 0, not -1
        stats.completed(1, 1); // id 1 was approved in dimension 0, not 1
        stats.suspended(0, 9); // suspended, retried and completed again in this run: still one placement
        stats.completed(0, 9);
        assertEquals(1, stats.completions());
        assertEquals(1, stats.suspensions());
        assertEquals(3, stats.earlierRunPlacementsFinished());
        assertEquals(3, stats.approvals());
        stats.reset();
        assertEquals(0, stats.earlierRunPlacementsFinished());
        stats.completed(0, 1);
        assertEquals(0, stats.completions(), "after a reset, earlier approvals are earlier-run placements");
        assertEquals(1, stats.earlierRunPlacementsFinished());
    }

    @Test
    void aPlacementOfThisRunRetriedAndCompletedCountsOnlyAsSuspended() {
        GenerationStats stats = new GenerationStats();
        stats.approved(0, 4);
        stats.approved(0, 5);
        assertEquals(false, stats.outcomeCounted(0, 4));
        stats.suspended(0, 4);
        stats.suspended(0, 4); // its retry stopped again
        stats.completed(0, 4); // a later retry or generation completed it
        assertEquals(true, stats.outcomeCounted(0, 4));
        assertEquals(false, stats.outcomeCounted(0, 5));
        assertEquals(java.util.Collections.singleton(5L), stats.openApprovals().get(0),
                "the unfinished placements are looked up only among approvals with no counted outcome");
        assertEquals(1, stats.suspensions());
        assertEquals(0, stats.completions());
        assertEquals(0, stats.earlierRunPlacementsFinished());
        stats.reset();
        assertEquals(false, stats.outcomeCounted(0, 4));
    }

    @Test
    void previewsInsideAnotherPopulationAreCounted() {
        GenerationStats stats = new GenerationStats();
        stats.previewed(10);
        stats.populationStarted();
        stats.previewed(10);
        stats.previewed(10);
        stats.populationEnded();
        stats.previewed(10);
        org.junit.jupiter.api.Assertions.assertEquals(4, stats.previews());
        org.junit.jupiter.api.Assertions.assertEquals(2, stats.nestedPreviews());
        stats.foundationNeeded(0);
        stats.foundationNeeded(5);
        stats.foundationNeeded(-1);
        org.junit.jupiter.api.Assertions.assertEquals("0: 1, 1-2: 0, 3-4: 0, 5-6: 1, 7-8: 0, 9-16: 0, 17-32: 0, deeper than the type allows: 1",
                stats.foundationReport());
    }
}
