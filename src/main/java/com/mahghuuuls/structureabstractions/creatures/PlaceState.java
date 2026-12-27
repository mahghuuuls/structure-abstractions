package com.mahghuuuls.structureabstractions.creatures;

import java.util.Arrays;
import java.util.Random;

/**
 * The numbers of one creature place and every rule about them: which group was chosen, what of it
 * is still to come and how many creatures were made. It knows nothing of the game, only what the
 * place's {@link Menu} says is there now. A group is chosen once and kept, also when a mod of one
 * of its creatures goes: then only that creature is dropped. When nothing of the chosen group is
 * left before the first creature was made, a place chooses again.
 * <p>
 * Locked, as the game may save a chunk on another thread while the server stops.
 */
final class PlaceState {

    /** What the author gave the place, numbered as the author wrote it, and what of it exists in this game. */
    interface Menu {
        int groups();

        /** The weight of a group, or 0 when none of its creatures exists now. */
        int weight(int group);

        int creatures(int group);

        /** Whether the creature exists in this game. */
        boolean exists(int group, int creature);

        int least(int group, int creature);

        int most(int group, int creature);
    }

    static final int NONE = -1;

    private int made;
    private int group;
    /** By creature of the chosen group: how many are still to come. */
    private int[] rest;
    private boolean changed;

    /** A place that never worked. */
    PlaceState() {
        this(0, NONE, new int[0]);
    }

    /** A place as it was saved. */
    PlaceState(int made, int group, int[] rest) {
        this.made = made;
        this.group = group;
        this.rest = rest.clone();
    }

    /** How many creatures were made; the number of the next one, counted from 0. */
    synchronized int made() {
        return made;
    }

    /** The chosen group, or {@link #NONE}. */
    synchronized int group() {
        return group;
    }

    synchronized int[] rest() {
        return rest.clone();
    }

    /** Whether everything the place gives has come. */
    synchronized boolean finished() {
        return made > 0 && waiting() == NONE;
    }

    /** Whether the numbers may have changed since the last call, so that they must be saved again. */
    synchronized boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** Which creature of the {@link #group} comes next, or {@link #NONE} when none does. Chooses the group when the place has none. */
    synchronized int next(Menu menu, Random random) {
        settle(menu);
        if (made == 0 && waiting() == NONE) {
            choose(menu, random);
        }
        return waiting();
    }

    /** Counts one creature of the chosen group that joined the world. */
    synchronized void count(int creature) {
        rest[creature]--;
        made++;
        changed = true;
    }

    /** Drops what does not exist now from what is still to come. */
    private void settle(Menu menu) {
        int size = group >= 0 && group < menu.groups() ? menu.creatures(group) : 0;
        if (rest.length != size) {
            rest = Arrays.copyOf(rest, size);
            changed = true;
        }
        for (int i = 0; i < size; i++) {
            if (rest[i] != 0 && !menu.exists(group, i)) {
                rest[i] = 0;
                changed = true;
            }
        }
    }

    private int waiting() {
        for (int i = 0; i < rest.length; i++) {
            if (rest[i] > 0) {
                return i;
            }
        }
        return NONE;
    }

    private void choose(Menu menu, Random random) {
        long all = 0;
        for (int g = 0; g < menu.groups(); g++) {
            all += menu.weight(g);
        }
        if (all == 0) {
            return;
        }
        long at = (long) (random.nextDouble() * all);
        int chosen = 0;
        while (at >= menu.weight(chosen)) {
            at -= menu.weight(chosen++);
        }
        group = chosen;
        changed = true;
        rest = new int[menu.creatures(chosen)];
        for (int i = 0; i < rest.length; i++) {
            if (menu.exists(chosen, i)) {
                int least = menu.least(chosen, i);
                rest[i] = least + random.nextInt(menu.most(chosen, i) - least + 1);
            }
        }
    }
}
