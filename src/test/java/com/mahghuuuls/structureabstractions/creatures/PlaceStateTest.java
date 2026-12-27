package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class PlaceStateTest {

    /** Contents that a test can change, as a removed mod does. */
    private static final class Contents implements PlaceState.Menu {
        final int[] weights;
        /** By group and creature: least, most. */
        final int[][][] counts;
        final boolean[][] there;

        Contents(int[] weights, int[][][] counts) {
            this.weights = weights;
            this.counts = counts;
            this.there = new boolean[counts.length][];
            for (int g = 0; g < counts.length; g++) {
                there[g] = new boolean[counts[g].length];
                java.util.Arrays.fill(there[g], true);
            }
        }

        boolean usable(int g) {
            for (boolean b : there[g]) {
                if (b) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public int groups() {
            return weights.length;
        }

        @Override
        public int weight(int g) {
            return usable(g) ? weights[g] : 0;
        }

        @Override
        public int creatures(int g) {
            return counts[g].length;
        }

        @Override
        public boolean exists(int g, int c) {
            return there[g][c];
        }

        @Override
        public int least(int g, int c) {
            return counts[g][c][0];
        }

        @Override
        public int most(int g, int c) {
            return counts[g][c][1];
        }
    }

    private static int[] n(int least, int most) {
        return new int[] { least, most };
    }

    @Test
    void groupsComeByTheirWeight() {
        Contents c = new Contents(new int[] { 3, 1 }, new int[][][] { { n(1, 1) }, { n(1, 1) } });
        Random random = new Random(5);
        int first = 0;
        for (int i = 0; i < 20000; i++) {
            PlaceState s = new PlaceState();
            assertEquals(0, s.next(c, random));
            first += s.group() == 0 ? 1 : 0;
        }
        assertTrue(first > 14700 && first < 15300, "3 of 4 expected, got " + first);
    }

    @Test
    void eachCountOfARangeComesEquallyOften() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(2, 4) } });
        Random random = new Random(6);
        int[] seen = new int[6];
        for (int i = 0; i < 30000; i++) {
            PlaceState s = new PlaceState();
            s.next(c, random);
            seen[s.rest()[0]]++;
        }
        assertEquals(0, seen[1] + seen[5]);
        for (int k = 2; k <= 4; k++) {
            assertTrue(seen[k] > 9600 && seen[k] < 10400, k + " came " + seen[k] + " times");
        }
    }

    @Test
    void theHighestWeightsAndCountsWork() {
        int big = Integer.MAX_VALUE;
        Contents c = new Contents(new int[] { big, big, big }, new int[][][] { { n(1, big) }, { n(1, big) }, { n(big, big) } });
        Random random = new Random(7);
        int[] seen = new int[3];
        for (int i = 0; i < 3000; i++) {
            PlaceState s = new PlaceState();
            s.next(c, random);
            seen[s.group()]++;
            assertTrue(s.rest()[0] > 0);
        }
        assertTrue(seen[0] > 800 && seen[1] > 800 && seen[2] > 800);
    }

    @Test
    void aPlaceWithNothingThereWaitsAndChoosesLater() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(2, 2) } });
        c.there[0][0] = false;
        PlaceState s = new PlaceState();
        assertEquals(PlaceState.NONE, s.next(c, new Random(1)));
        assertEquals(PlaceState.NONE, s.group());
        c.there[0][0] = true;
        assertEquals(0, s.next(c, new Random(1)));
    }

    @Test
    void aLostGroupIsChosenAgainOnlyBeforeTheFirstCreature() {
        Contents c = new Contents(new int[] { 1000000, 1 }, new int[][][] { { n(2, 2) }, { n(1, 1) } });
        PlaceState fresh = new PlaceState();
        fresh.next(c, new Random(1));
        PlaceState begun = new PlaceState();
        begun.next(c, new Random(1));
        begun.count(0);
        assertEquals(0, fresh.group());
        assertEquals(0, begun.group());
        c.there[0][0] = false;
        assertEquals(0, fresh.next(c, new Random(1)));
        assertEquals(1, fresh.group());
        assertEquals(PlaceState.NONE, begun.next(c, new Random(1)));
        assertEquals(0, begun.group());
    }

    @Test
    void aGroupThatGotShorterOrLongerLosesNothingElse() {
        PlaceState s = new PlaceState(1, 0, new int[] { 1, 2, 3 });
        assertEquals(0, s.next(new Contents(new int[] { 1 }, new int[][][] { { n(2, 2), n(2, 2) } }), new Random(1)));
        assertArrayEquals(new int[] { 1, 2 }, s.rest());
        assertTrue(s.takeChanged(), "the shorter list must be saved");
        assertTrue(!s.takeChanged());
        PlaceState longer = new PlaceState(1, 0, new int[] { 1 });
        longer.next(new Contents(new int[] { 1 }, new int[][][] { { n(1, 1), n(5, 5) } }), new Random(1));
        assertArrayEquals(new int[] { 1, 0 }, longer.rest());
        PlaceState gone = new PlaceState(1, 4, new int[] { 7 });
        assertEquals(PlaceState.NONE, gone.next(new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }), new Random(1)));
    }

    private static String numbers(PlaceState s) {
        return s.made() + " " + s.group() + " " + java.util.Arrays.toString(s.rest());
    }

    /** Many places with random contents live random lives with mods that come and go and are saved between; a list of names is the model. */
    @Test
    void randomCoursesFollowASimpleModel() {
        Random r = new Random(11);
        int finished = 0;
        for (int run = 0; run < 20000; run++) {
            int groups = 1 + r.nextInt(3);
            int[] weights = new int[groups];
            int[][][] counts = new int[groups][][];
            for (int g = 0; g < groups; g++) {
                weights[g] = 1 + r.nextInt(5);
                counts[g] = new int[1 + r.nextInt(3)][];
                for (int k = 0; k < counts[g].length; k++) {
                    int least = 1 + r.nextInt(3);
                    counts[g][k] = n(least, least + r.nextInt(3));
                }
            }
            Contents c = new Contents(weights, counts);
            PlaceState s = new PlaceState();
            java.util.List<Integer> owed = null;
            int group = -1;
            int made = 0;
            for (int step = 0; step < 40; step++) {
                if (r.nextInt(6) == 0) {
                    int g = r.nextInt(groups);
                    int k = r.nextInt(counts[g].length);
                    c.there[g][k] = !c.there[g][k];
                }
                if (r.nextInt(4) == 0) {
                    s = new PlaceState(s.made(), s.group(), s.rest());
                }
                s.takeChanged();
                String before = numbers(s);
                boolean done = s.finished();
                int next = s.next(c, r);
                assertTrue(s.takeChanged() || numbers(s).equals(before), "each change is told");
                assertTrue(!done || next == PlaceState.NONE);
                if (owed != null) {
                    int g = group;
                    owed.removeIf(k -> !c.there[g][k]);
                }
                if (made == 0 && (owed == null || owed.isEmpty())) {
                    boolean any = false;
                    for (int g = 0; g < groups; g++) {
                        any |= c.usable(g);
                    }
                    if (!any) {
                        assertEquals(PlaceState.NONE, next);
                        continue;
                    }
                    group = s.group();
                    assertTrue(c.usable(group));
                    owed = new java.util.ArrayList<>();
                    int[] rest = s.rest();
                    for (int k = 0; k < rest.length; k++) {
                        assertTrue(c.there[group][k] ? rest[k] >= counts[group][k][0] && rest[k] <= counts[group][k][1] : rest[k] == 0);
                        for (int i = 0; i < rest[k]; i++) {
                            owed.add(k);
                        }
                    }
                }
                assertEquals(group, s.group());
                if (owed.isEmpty()) {
                    assertEquals(PlaceState.NONE, next);
                    assertTrue(s.finished());
                    finished++;
                    break;
                }
                assertEquals((int) owed.get(0), next);
                if (r.nextInt(5) > 0) {
                    s.count(next);
                    owed.remove(0);
                    made++;
                }
                assertEquals(made, s.made());
            }
        }
        assertTrue(finished > 15000, "only " + finished + " courses came to their end");
    }
}
