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
        stats.populationsRunning(1);
        stats.previewed(10);
        stats.previewed(10);
        stats.populationsRunning(0);
        stats.previewed(10);
        org.junit.jupiter.api.Assertions.assertEquals(4, stats.previews());
        org.junit.jupiter.api.Assertions.assertEquals(2, stats.nestedPreviews());
        stats.foundationNeeded(0);
        stats.foundationNeeded(5);
        stats.foundationNeeded(-1);
        org.junit.jupiter.api.Assertions.assertEquals("0: 1, 1-2: 0, 3-4: 0, 5-6: 1, 7-8: 0, 9-16: 0, 17-32: 0, deeper than the type allows: 1",
                stats.foundationReport());
    }

    @Test
    void theDecisionsThatReadASiteAreTimedForEachType() {
        GenerationStats stats = new GenerationStats();
        net.minecraft.util.ResourceLocation a = new net.minecraft.util.ResourceLocation("test:a");
        for (int ms : new int[] {9, 1, 3}) {
            stats.siteDecided(a, ms == 3, ms * 1000000L);
        }
        stats.siteDecided(new net.minecraft.util.ResourceLocation("test:b"), false, 500000);
        assertEquals("[test:a: 3 decisions read the site, 1 approved, median 3.000 ms, worst 9.000 ms,"
                + " test:b: 1 decisions read the site, 0 approved, median 0.500 ms, worst 0.500 ms]", stats.siteDecisionsReport().toString());
        for (int i = 0; i < 1000; i++) {
            stats.siteDecided(a, false, 2000000);
        }
        assertEquals("test:a: 1003 decisions read the site, 1 approved, median 2.000 ms (of the last 1000), worst 9.000 ms",
                stats.siteDecisionsReport().get(0), "the worst is of all of them");
        stats.reset();
        assertEquals(0, stats.siteDecisionsReport().size());
    }
}
