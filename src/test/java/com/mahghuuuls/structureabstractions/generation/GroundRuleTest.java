package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.generation.GroundRule.Kind;

class GroundRuleTest {

    /** A column described from height 0 upward: G ground, . passed over, F falling. */
    private static GroundRule.Column column(String fromBottom) {
        return y -> {
            if (y < 0 || y >= fromBottom.length()) {
                return Kind.PASSED_OVER;
            }
            char c = fromBottom.charAt(y);
            return c == 'G' ? Kind.GROUND : c == 'F' ? Kind.FALLING : Kind.PASSED_OVER;
        };
    }

    @Test
    void theFirstGroundUnderAHeightIsFound() {
        assertEquals(3, GroundRule.groundBelow(column("GGGG...."), 7, 4));
        assertEquals(Terrain.NONE, GroundRule.groundBelow(column("GGGG...."), 7, 3), "4 to 7 hold no ground");
        assertEquals(5, GroundRule.groundBelow(column("GGGG.G.."), 5, 0));
    }

    @Test
    void fallingBlocksCountOnlyWhenTheWholeRunRestsOnGround() {
        assertEquals(5, GroundRule.groundBelow(column("GGGFFF.."), 7, 4), "a run of three on ground holds");
        assertEquals(1, GroundRule.groundBelow(column("GG..FF.."), 7, 6), "a run of two over a cave falls");
        assertEquals(1, GroundRule.groundBelow(column("GG..F..."), 7, 6), "a single one over a cave falls");
        assertEquals(Terrain.NONE, GroundRule.groundBelow(column("GG..FF.."), 7, 4), "no ground down to 3");
        assertEquals(Terrain.NONE, GroundRule.groundBelow(column("FFF....."), 7, 7), "a run on the bottom of the world holds nothing");
    }

    /** Block kinds from height 0 upward: S solid, F falling, . open, W water, L lava. */
    private static GroundRule.Kinds kinds(String fromBottom) {
        return y -> {
            if (y < 0 || y >= fromBottom.length()) {
                return ChunkSummary.Kind.OPEN;
            }
            switch (fromBottom.charAt(y)) {
                case 'S':
                    return ChunkSummary.Kind.SOLID;
                case 'F':
                    return ChunkSummary.Kind.FALLING;
                case 'W':
                    return ChunkSummary.Kind.WATER;
                case 'L':
                    return ChunkSummary.Kind.LAVA;
                default:
                    return ChunkSummary.Kind.OPEN;
            }
        };
    }

    @Test
    void groundHeightIsTheFirstBlockThatIsNotOpenOrALiquid() {
        assertEquals(3, GroundRule.groundHeight(kinds("SSSS...."), 7, false));
        assertEquals(Terrain.LIQUID, GroundRule.groundHeight(kinds("SSSSWW.."), 7, false));
        assertEquals(3, GroundRule.groundHeight(kinds("SSSSWW.."), 7, true), "allowed water is passed over");
        assertEquals(Terrain.LIQUID, GroundRule.groundHeight(kinds("SSSSL..."), 7, true), "lava is never allowed");
        assertEquals(4, GroundRule.groundHeight(kinds("SSSSF..."), 7, false), "a falling block on top is the ground height");
        assertEquals(3, GroundRule.groundHeight(kinds("SSSS..S."), 5, false), "the search starts at the given top");
        assertEquals(0, GroundRule.groundHeight(kinds("........"), 7, false));
    }

    @Test
    void theSearchKindPassesOverOpenSpaceAndLiquids() {
        assertEquals(Kind.GROUND, GroundRule.searchKind(ChunkSummary.Kind.SOLID));
        assertEquals(Kind.FALLING, GroundRule.searchKind(ChunkSummary.Kind.FALLING));
        assertEquals(Kind.PASSED_OVER, GroundRule.searchKind(ChunkSummary.Kind.OPEN));
        assertEquals(Kind.PASSED_OVER, GroundRule.searchKind(ChunkSummary.Kind.WATER));
        assertEquals(Kind.PASSED_OVER, GroundRule.searchKind(ChunkSummary.Kind.LAVA));
    }
}
