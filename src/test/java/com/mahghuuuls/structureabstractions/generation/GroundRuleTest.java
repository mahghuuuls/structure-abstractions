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
}
