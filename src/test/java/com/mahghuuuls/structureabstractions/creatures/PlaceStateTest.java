package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class PlaceStateTest {

    /** Contents that a test can change, as a removed mod does. */
    private static final class Contents implements PlaceState.Menu {
        final int[] weights;
        /** By group and creature: least, most. */
        final int[][][] counts;
        final boolean[][] there;

        boolean returns;
        int total;
        int mostAlive;
        int leastWait;
        int mostWait;

        Contents returning(int total, int mostAlive, int leastWait, int mostWait) {
            this.returns = true;
            this.total = total;
            this.mostAlive = mostAlive;
            this.leastWait = leastWait;
            this.mostWait = mostWait;
            return this;
        }

        @Override
        public boolean returns() {
            return returns;
        }

        @Override
        public int total() {
            return total;
        }

        @Override
        public int mostAlive() {
            return mostAlive;
        }

        @Override
        public int leastWait() {
            return leastWait;
        }

        @Override
        public int mostWait() {
            return mostWait;
        }

        Contents(int[] weights, int[][][] counts) {
            this.weights = weights;
            this.counts = counts;
            this.there = new boolean[counts.length][];
            for (int g = 0; g < counts.length; g++) {
                there[g] = new boolean[counts[g].length];
                Arrays.fill(there[g], true);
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

    private static PlaceState saved(int made, int group, int[] rest) {
        return new PlaceState(made, made, group, rest, new int[0], new int[0], PlaceState.NONE);
    }

    /** As after a save and a load. */
    private static PlaceState again(PlaceState s) {
        return new PlaceState(s.made(), s.nextNumber(), s.group(), s.rest(), s.living(), s.owed(), s.waits());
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
            assertEquals(0, s.next(c, random, 20));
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
            s.next(c, random, 20);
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
            s.next(c, random, 20);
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
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(PlaceState.NONE, s.group());
        c.there[0][0] = true;
        assertEquals(0, s.next(c, new Random(1), 20));
    }

    @Test
    void aLostGroupIsChosenAgainOnlyBeforeTheFirstCreature() {
        Contents c = new Contents(new int[] { 1000000, 1 }, new int[][][] { { n(2, 2) }, { n(1, 1) } });
        PlaceState fresh = new PlaceState();
        fresh.next(c, new Random(1), 20);
        PlaceState begun = new PlaceState();
        begun.next(c, new Random(1), 20);
        begun.count(0, UUID.randomUUID());
        assertEquals(0, fresh.group());
        assertEquals(0, begun.group());
        c.there[0][0] = false;
        assertEquals(0, fresh.next(c, new Random(1), 20));
        assertEquals(1, fresh.group());
        assertEquals(PlaceState.NONE, begun.next(c, new Random(1), 20));
        assertEquals(0, begun.group());
    }

    @Test
    void aGroupThatGotShorterOrLongerLosesNothingElse() {
        PlaceState s = saved(1, 0, new int[] { 1, 2, 3 });
        assertEquals(0, s.next(new Contents(new int[] { 1 }, new int[][][] { { n(2, 2), n(2, 2) } }), new Random(1), 20));
        assertArrayEquals(new int[] { 1, 2 }, s.rest());
        assertTrue(s.takeChanged(), "the shorter list must be saved");
        assertTrue(!s.takeChanged());
        PlaceState longer = saved(1, 0, new int[] { 1 });
        longer.next(new Contents(new int[] { 1 }, new int[][][] { { n(1, 1), n(5, 5) } }), new Random(1), 20);
        assertArrayEquals(new int[] { 1, 0 }, longer.rest());
        PlaceState gone = saved(1, 4, new int[] { 7 });
        assertEquals(PlaceState.NONE, gone.next(new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }), new Random(1), 20));
    }

    private static String numbers(PlaceState s) {
        return s.made() + " " + s.nextNumber() + " " + s.group() + " " + Arrays.toString(s.rest()) + " " + Arrays.toString(s.living()) + " " + Arrays.toString(s.owed()) + " " + s.waits();
    }

    /** What is saved can only be another than before when the place says so. */
    private static String told(PlaceState s, String before) {
        String now = numbers(s);
        assertTrue(s.takeChanged() || now.equals(before), "not told: " + before + " became " + now);
        return now;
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
            List<Integer> owed = null;
            int group = -1;
            int made = 0;
            for (int step = 0; step < 40; step++) {
                if (r.nextInt(6) == 0) {
                    int g = r.nextInt(groups);
                    int k = r.nextInt(counts[g].length);
                    c.there[g][k] = !c.there[g][k];
                }
                if (r.nextInt(4) == 0) {
                    s = again(s);
                }
                s.takeChanged();
                String before = numbers(s);
                boolean done = s.finished();
                int next = s.next(c, r, 20);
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
                    owed = new ArrayList<>();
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
                    assertTrue(again(s).isDone(c), "also when it was loaded just now");
                    finished++;
                    break;
                }
                assertEquals((int) owed.get(0), next);
                assertFalse(s.isDone(c), "something is still to come");
                assertEquals(owed.size(), s.outstanding(c));
                if (r.nextInt(5) > 0) {
                    s.count(next, UUID.randomUUID());
                    owed.remove(0);
                    made++;
                }
                assertEquals(made, s.made());
            }
        }
        assertTrue(finished > 15000, "only " + finished + " courses came to their end");
    }

    /** One living creature of the model. */
    private static final class Body {
        final UUID id = UUID.randomUUID();
        final int number;
        final int group;
        final int creature;

        Body(int number, int group, int creature) {
            this.number = number;
            this.group = group;
            this.creature = creature;
        }
    }

    /** Places whose creatures return live random lives: they arrive, die, are taken by Peaceful, and are saved between. */
    @Test
    void returningPlacesFollowASimpleModel() {
        Random r = new Random(12);
        int finished = 0;
        int waited = 0;
        for (int run = 0; run < 10000; run++) {
            int groups = 1 + r.nextInt(3);
            int[] weights = new int[groups];
            int[][][] counts = new int[groups][][];
            for (int g = 0; g < groups; g++) {
                weights[g] = 1 + r.nextInt(5);
                counts[g] = new int[1 + r.nextInt(2)][];
                for (int k = 0; k < counts[g].length; k++) {
                    int least = 1 + r.nextInt(3);
                    counts[g][k] = n(least, least + r.nextInt(3));
                }
            }
            int least = 20 * (1 + r.nextInt(3));
            Contents c = new Contents(weights, counts).returning(1 + r.nextInt(25), 1 + r.nextInt(6), least, least + 20 * r.nextInt(4));
            PlaceState s = new PlaceState();
            List<Body> living = new ArrayList<>();
            int made = 0;
            int number = 0;
            String saved = numbers(s);
            // Ticks since the wait began, or -1.
            int ticks = -1;
            for (int step = 0; step < 2000 && made < c.total; step++) {
                if (r.nextInt(4) == 0) {
                    s = again(s);
                }
                // As in the game: one look with the time that passed, then one after each arrival, until nothing comes.
                for (int passed = 20; made < c.total; passed = 0) {
                    boolean open = Arrays.stream(s.rest()).sum() > 0;
                    boolean full = living.size() >= c.mostAlive;
                    boolean filled = made >= c.mostAlive;
                    int next = s.next(c, r, passed);
                    saved = told(s, saved);
                    if (full) {
                        assertEquals(PlaceState.NONE, next, "the most alive is there");
                    } else if (open || !filled) {
                        assertTrue(next != PlaceState.NONE, "nothing to wait for");
                        ticks = open ? ticks : -1;
                    } else if (ticks < 0) {
                        assertEquals(PlaceState.NONE, next, "the wait begins");
                        ticks = passed > 0 ? 0 : ticks;
                    } else {
                        ticks += passed;
                        assertTrue(next == PlaceState.NONE ? ticks < c.mostWait : ticks >= c.leastWait, next + " after " + ticks);
                        if (next != PlaceState.NONE) {
                            ticks = -1;
                            waited++;
                        }
                    }
                    if (next == PlaceState.NONE || r.nextInt(6) == 0) {
                        break;
                    }
                    assertTrue(Arrays.stream(s.rest()).sum() <= Math.min(c.mostAlive - living.size(), c.total - made), "a group is cut");
                    assertTrue(open || filled || Arrays.stream(s.rest()).sum() <= c.mostAlive - made, "the first ones");
                    Body body = new Body(s.nextNumber(), s.group(), next);
                    assertEquals(number++, body.number, "numbers never come twice");
                    s.count(next, body.id);
                    saved = told(s, saved);
                    living.add(body);
                    made++;
                }
                for (Body body : new ArrayList<>(living)) {
                    int luck = r.nextInt(12);
                    if (luck == 0) {
                        s.gone(body.id);
                        s.gone(body.id);
                        living.remove(body);
                    } else if (luck == 1) {
                        s.taken(body.id, body.number, body.group, body.creature);
                        s.gone(body.id);
                        living.remove(body);
                        made--;
                        assertTrue(!s.finished(), "one can come again");
                    } else if (luck == 2) {
                        s.seen(c, r, body.id, body.number, body.group, body.creature, true);
                    }
                    saved = told(s, saved);
                }
                assertEquals(made, s.made());
                assertEquals(living.size(), s.alive());
            }
            if (made == c.total) {
                finished++;
                for (int i = 0; i < 20; i++) {
                    assertEquals(PlaceState.NONE, s.next(c, r, 20));
                    assertTrue(s.finished());
                    assertTrue(again(s).isDone(c), "also when it was loaded just now");
                }
            }
        }
        assertTrue(finished > 9000 && waited > 9000, finished + " came to their end, " + waited + " waits");
    }

    /** One that was away comes back while a group arrives: the rest of that group does not come later without a wait. */
    @Test
    void aGroupThatIsCutByOneThatComesBackIsNotKept() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(3, 3) } }).returning(20, 3, 100, 100);
        PlaceState s = new PlaceState();
        Random r = new Random(1);
        for (int i = 0; i < 3; i++) {
            UUID id = UUID.randomUUID();
            assertEquals(0, s.next(c, r, 20));
            s.count(0, id);
            s.gone(id);
        }
        for (int ticks = 0; ticks <= 80; ticks += 20) {
            assertEquals(PlaceState.NONE, s.next(c, r, 20), "waits after " + ticks);
        }
        assertEquals(0, s.next(c, r, 20));
        UUID first = UUID.randomUUID();
        s.count(0, first);
        s.takeChanged();
        s.seen(c, r, UUID.randomUUID(), 0, 0, 0, true);
        assertTrue(s.takeChanged(), "one more lives");
        s.seen(c, r, UUID.randomUUID(), 0, 0, 0, true);
        s.takeChanged();
        assertEquals(PlaceState.NONE, s.next(c, r, 20));
        assertTrue(s.takeChanged(), "the rest is dropped");
        s.gone(first);
        for (int ticks = 0; ticks <= 80; ticks += 20) {
            assertEquals(PlaceState.NONE, s.next(c, r, 20), "waits after " + ticks);
        }
        assertEquals(0, s.next(c, r, 20));
    }

    @Test
    void whatPeacefulTookFromAPlaceThatWorksOnceIsTheOneThatComesAgain() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1), n(1, 1) } });
        PlaceState s = new PlaceState();
        Random r = new Random(1);
        UUID boss = UUID.randomUUID();
        s.count(s.next(c, r, 20), UUID.randomUUID());
        s.count(s.next(c, r, 20), boss);
        assertEquals(PlaceState.NONE, s.next(c, r, 20));
        assertTrue(s.finished());
        s.taken(boss, 1, 0, 1);
        s.taken(boss, 1, 0, 1);
        assertEquals(1, s.made(), "told twice, taken once");
        assertTrue(!s.finished(), "one can come again");
        assertEquals(1, s.next(c, r, 20));
        s.count(1, UUID.randomUUID());
        assertEquals(PlaceState.NONE, s.next(c, r, 20));
        assertEquals(2, s.made());
    }

    @Test
    void aPlaceThatACrashSetBackTakesWhatItSees() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(3, 3), n(2, 2) } });
        PlaceState s = new PlaceState();
        UUID walked = UUID.randomUUID();
        s.seen(c, new Random(1), walked, 3, 0, 1, true);
        assertEquals(1, s.made());
        assertEquals(1, s.alive());
        assertArrayEquals(new int[] { 3, 1 }, s.rest());
        assertEquals(4, s.nextNumber());
        s.seen(c, new Random(1), walked, 3, 0, 1, true);
        assertEquals(1, s.made(), "the same creature again changes nothing");
        s.takeChanged();
        s.seen(c, new Random(1), UUID.randomUUID(), 5, 0, 0, false);
        assertTrue(s.takeChanged(), "a corpse that counts is told");
        assertEquals(2, s.made());
        assertEquals(1, s.alive(), "a corpse does not live");
        assertArrayEquals(new int[] { 2, 1 }, s.rest());
    }

    @Test
    void ofTwoThatPeacefulTookFromAPlaceForOneOnlyOneComesAgain() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } });
        PlaceState s = new PlaceState();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        s.count(s.next(c, new Random(1), 20), first);
        s.taken(first, 0, 0, 0);
        s.count(s.next(c, new Random(1), 20), second);
        s.seen(c, new Random(1), first, 0, 0, 0, true);
        s.taken(first, 0, 0, 0);
        s.takeChanged();
        s.taken(second, 1, 0, 0);
        assertTrue(s.takeChanged(), "one less lives");
        assertEquals(0, s.made());
        assertEquals(0, s.alive());
        s.count(s.next(c, new Random(1), 20), UUID.randomUUID());
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20), "one boss, not two");
    }

    @Test
    void whatPeacefulTookComesOnceAndIsNotOwedWhenItIsThereAfterAll() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } });
        PlaceState s = new PlaceState();
        UUID boss = UUID.randomUUID();
        assertEquals(0, s.next(c, new Random(1), 20));
        s.count(0, boss);
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        s.taken(boss, 0, 0, 0);
        PlaceState twin = again(s);
        assertEquals(0, s.next(c, new Random(1), 20));
        s.count(0, UUID.randomUUID());
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(1, s.made());
        twin.seen(c, new Random(1), boss, 0, 0, 0, true);
        assertEquals(1, twin.made());
        assertEquals(PlaceState.NONE, twin.next(c, new Random(1), 20));
    }

    @Test
    void theIdsOfTheLivingAreSaved() {
        PlaceState s = saved(0, 0, new int[] { 2 });
        UUID a = new UUID(-1L, Long.MIN_VALUE);
        UUID b = new UUID(0x8000000080000000L, 0x00000001FFFFFFFFL);
        s.count(0, a);
        s.count(0, b);
        PlaceState loaded = again(s);
        assertEquals(2, loaded.alive());
        loaded.gone(a);
        loaded.gone(b);
        assertEquals(0, loaded.alive());
    }

    @Test
    void eachWaitOfTheRangeComes() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }).returning(Integer.MAX_VALUE, 1, 20, 80);
        Random random = new Random(8);
        PlaceState s = new PlaceState();
        boolean[] seen = new boolean[82];
        for (int i = 0; i < 3000; i++) {
            UUID id = UUID.randomUUID();
            assertEquals(0, s.next(c, random, 0));
            s.count(0, id);
            s.gone(id);
            assertEquals(PlaceState.NONE, s.next(c, random, 1));
            int waited = 1;
            while (s.next(c, random, 1) == PlaceState.NONE) {
                assertTrue(++waited < seen.length, "the wait ends");
            }
            seen[waited] = true;
        }
        for (int i = 0; i < seen.length; i++) {
            assertEquals(i >= 20 && i <= 80, seen[i], "a wait of " + i);
        }
    }

    @Test
    void aShorterWaitHoldsForAPlaceThatWaits() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }).returning(5, 1, 20000000, 20000000);
        PlaceState s = new PlaceState();
        UUID id = UUID.randomUUID();
        s.next(c, new Random(1), 20);
        s.count(0, id);
        s.gone(id);
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        c.returning(5, 1, 40, 60);
        s = again(s);
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(0, s.next(c, new Random(1), 20));
    }

    /** Each is killed as it comes: a group is cut to what is missing from the first ones. */
    @Test
    void theFirstOnesAreNeverMoreThanMayLiveAtOnce() {
        for (int size = 1; size <= 5; size++) {
            for (int most = 1; most <= 7; most++) {
                Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(size, size) } }).returning(100, most, 40, 40);
                PlaceState s = new PlaceState();
                int came = 0;
                while (s.next(c, new Random(1), 20) != PlaceState.NONE) {
                    UUID id = UUID.randomUUID();
                    s.count(0, id);
                    s.gone(id);
                    assertTrue(++came <= most, size + " in a group, at most " + most);
                }
                assertEquals(most, came, size + " in a group");
            }
        }
    }

    /** A place without room for all, or whose creatures are killed fast, also waits. */
    @Test
    void groupsWaitAlsoWhenTheMostNeverLivedAtOnce() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }).returning(100, 4, 40, 40);
        PlaceState s = new PlaceState();
        for (int i = 0; i < 4; i++) {
            assertEquals(0, s.next(c, new Random(1), 20), "the first four do not wait");
            UUID id = UUID.randomUUID();
            s.count(0, id);
            s.gone(id);
        }
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(PlaceState.NONE, s.next(c, new Random(1), 20));
        assertEquals(0, s.next(c, new Random(1), 20));
    }

    /** Peaceful took one, another came for it, and then the first is there after all. */
    @Test
    void aCreatureThatIsThereAfterAllNeverMakesTheCountNegative() {
        Contents c = new Contents(new int[] { 1 }, new int[][][] { { n(1, 1) } }).returning(Integer.MAX_VALUE, 2, 20, 20);
        PlaceState s = new PlaceState();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        s.next(c, new Random(1), 20);
        s.count(0, a);
        s.taken(a, 0, 0, 0);
        assertEquals(0, s.next(c, new Random(1), 20));
        s.count(0, b);
        assertEquals(0, s.owed().length);
        s.seen(c, new Random(1), a, 0, 0, 0, true);
        assertEquals(1, s.made());
        s.taken(a, 0, 0, 0);
        s.taken(b, 1, 0, 0);
        assertEquals(0, s.made());
        assertEquals(0, s.next(c, new Random(1), 20));
    }

    @Test
    void aPlaceCanBeAskedAfterTheAuthorTookItsGroupAway() {
        Contents two = new Contents(new int[] {1, 1}, new int[][][] {{{1, 1}}, {{2, 2}, {1, 1}}});
        Contents one = new Contents(new int[] {1}, new int[][][] {{{1, 1}}});
        PlaceState waits = new PlaceState(0, 0, 1, new int[] {2, 1}, new int[0], new int[0], PlaceState.NONE);
        assertEquals(3, waits.outstanding(two));
        assertEquals(0, waits.outstanding(one));
        assertFalse(waits.isDone(one), "nothing came yet, so it chooses again");
        PlaceState begun = new PlaceState(1, 1, 1, new int[] {1, 1}, new int[0], new int[0], PlaceState.NONE);
        assertFalse(begun.isDone(two));
        assertTrue(begun.isDone(one), "nothing of its group is left");
        PlaceState fresh = new PlaceState();
        assertEquals(0, fresh.outstanding(two));
        assertFalse(fresh.isDone(two));
    }

    @Test
    void aPlaceWithoutAnyCreatureOfThisGameSaysSo() {
        Contents c = new Contents(new int[] {1, 1}, new int[][][] {{{1, 1}}, {{1, 1}}});
        assertTrue(PlaceState.givesAnything(c));
        c.there[0][0] = false;
        assertTrue(PlaceState.givesAnything(c));
        c.there[1][0] = false;
        assertFalse(PlaceState.givesAnything(c));
    }
}
