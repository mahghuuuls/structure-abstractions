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
}
