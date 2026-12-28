package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * The numbers of one creature place and every rule about them: which group was chosen, what of it
 * is still to come, how many creatures were made, who of them lives and how long the place still
 * waits. It knows nothing of the game, only what the place's {@link Menu} says is there now.
 * <p>
 * A place that works once chooses a group once and keeps it, also when a mod of one of its
 * creatures goes: then only that creature is dropped. When nothing of the chosen group is left
 * before the first creature was made, it chooses again. A place whose creatures return first
 * gives as many as may live at once, and then one group after each wait.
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

        /** Whether creatures come again. The numbers below have a meaning only then. */
        boolean returns();

        /** How many are made in all; {@link Integer#MAX_VALUE} for no end. */
        int total();

        int mostAlive();

        /** In ticks, as {@link #mostWait()}. */
        int leastWait();

        int mostWait();
    }

    static final int NONE = -1;

    private int made;
    /** The number of the next arrival. Never goes back, unlike {@link #made}. */
    private int nextNumber;
    private int group;
    /** By creature of the chosen group: how many are still to come. */
    private int[] rest;
    private final Set<UUID> living = new LinkedHashSet<>();
    /** The arrivals that Peaceful took and that did not come again yet. */
    private final Set<Integer> owed = new LinkedHashSet<>();
    /** Ticks until the next group, or {@link #NONE} when the wait has not begun. */
    private int wait;
    /** Not saved: nothing will come any more, unless something changes. */
    private boolean finished;
    private boolean changed;

    /** A place that never worked. */
    PlaceState() {
        this(0, 0, NONE, new int[0], new int[0], new int[0], NONE);
    }

    /** A place as it was saved. */
    PlaceState(int made, int nextNumber, int group, int[] rest, int[] living, int[] owed, int wait) {
        this.made = made;
        this.nextNumber = Math.max(made, nextNumber);
        this.group = group;
        this.rest = rest.clone();
        for (int i = 0; i + 3 < living.length; i += 4) {
            this.living.add(new UUID((long) living[i] << 32 | living[i + 1] & 0xFFFFFFFFL, (long) living[i + 2] << 32 | living[i + 3] & 0xFFFFFFFFL));
        }
        Arrays.stream(owed).forEach(this.owed::add);
        this.wait = wait;
    }

    /** How many creatures were made and count. */
    synchronized int made() {
        return made;
    }

    synchronized int nextNumber() {
        return nextNumber;
    }

    /** The chosen group, or {@link #NONE}. */
    synchronized int group() {
        return group;
    }

    synchronized int[] rest() {
        return rest.clone();
    }

    synchronized int alive() {
        return living.size();
    }

    synchronized List<UUID> ids() {
        return living.isEmpty() ? Collections.<UUID>emptyList() : new ArrayList<>(living);
    }

    /** Who lives, four numbers for each. */
    synchronized int[] living() {
        int[] out = new int[living.size() * 4];
        int i = 0;
        for (UUID id : living) {
            out[i++] = (int) (id.getMostSignificantBits() >> 32);
            out[i++] = (int) id.getMostSignificantBits();
            out[i++] = (int) (id.getLeastSignificantBits() >> 32);
            out[i++] = (int) id.getLeastSignificantBits();
        }
        return out;
    }

    synchronized int[] owed() {
        return owed.stream().mapToInt(i -> i).toArray();
    }

    /** Ticks until the next group, or {@link #NONE} when the place does not wait for time. */
    synchronized int waits() {
        return wait;
    }

    /** Whether everything the place gives has come, as far as the last call of {@link #next} saw. */
    synchronized boolean finished() {
        return finished;
    }

    /** Whether everything the place gives has come. Unlike {@link #finished}, also right for a place that was not asked since it was loaded. */
    synchronized boolean isDone(Menu menu) {
        return menu.returns() ? made >= menu.total() : made > 0 && outstanding(menu) == 0;
    }

    /** How many of the chosen group are still to come. Like {@link #isDone}, right at any time, also after the author changed the groups. */
    synchronized int outstanding(Menu menu) {
        int sum = 0;
        for (int i = 0; i < Math.min(rest.length, size(menu)); i++) {
            sum += menu.exists(group, i) ? rest[i] : 0;
        }
        return sum;
    }

    /** Whether anything of what the author wrote exists in this game. */
    static boolean givesAnything(Menu menu) {
        for (int g = 0; g < menu.groups(); g++) {
            if (menu.weight(g) > 0) {
                return true;
            }
        }
        return false;
    }

    /** How many creatures the chosen group has now; 0 when there is no such group. */
    private int size(Menu menu) {
        return group >= 0 && group < menu.groups() ? menu.creatures(group) : 0;
    }

    /** Whether the numbers may have changed since the last call, so that they must be saved again. */
    synchronized boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /**
     * Which creature of the {@link #group} comes next, or {@link #NONE} when none does now.
     * Chooses the group when it is time for one.
     *
     * @param passed the ticks that a player was near since the last call
     */
    synchronized int next(Menu menu, Random random, int passed) {
        settle(menu);
        if (menu.returns()) {
            int room = Math.min(menu.mostAlive() - living.size(), menu.total() - made);
            if (room <= 0) {
                // A group is cut there, not kept for later.
                changed |= waiting() != NONE;
                Arrays.fill(rest, 0);
                finished = isDone(menu);
                return NONE;
            }
            if (waiting() == NONE && waited(menu, random, passed)) {
                choose(menu, random);
                // The first ones are not more than may live at once, however soon they die.
                cut(made < menu.mostAlive() ? Math.min(room, menu.mostAlive() - made) : room);
            }
        } else if (made == 0 && waiting() == NONE) {
            choose(menu, random);
        } else {
            finished = isDone(menu);
        }
        return waiting();
    }

    /** Counts one creature of the chosen group that joined the world. */
    synchronized void count(int creature, UUID id) {
        rest[creature]--;
        made++;
        nextNumber++;
        living.add(id);
        owed.stream().findFirst().ifPresent(owed::remove);
        changed = true;
    }

    /** One of its creatures died or was removed. */
    synchronized void gone(UUID id) {
        changed |= living.remove(id);
    }

    /** One of its creatures was taken by Peaceful: nobody killed it, so it counts as not made. */
    synchronized void taken(UUID id, int number, int itsGroup, int creature) {
        if (living.remove(id)) {
            changed = true;
            // One that came back uncounted can be taken too: nothing comes for it.
            if (made > 0) {
                made--;
                owed.add(number);
                if (itsGroup == group && creature < rest.length) {
                    rest[creature]++;
                }
                finished = false;
            }
        }
    }

    /**
     * One of its creatures is in the world, and the place did not make it just now.
     *
     * @param menu   what the place gives, or null when that is not known
     * @param number the number of its arrival
     * @param lives  false for a corpse
     */
    synchronized void seen(@Nullable Menu menu, Random random, UUID id, int number, int itsGroup, int creature, boolean lives) {
        // Either the place was set back by a crash and the creature was not, or it was taken and is there after all.
        if (number >= nextNumber | owed.remove(number)) {
            nextNumber = Math.max(nextNumber, number + 1);
            made++;
            if (group == NONE && menu != null && itsGroup >= 0 && itsGroup < menu.groups()) {
                group = itsGroup;
                roll(menu, random);
            }
            if (itsGroup == group && creature >= 0 && creature < rest.length && rest[creature] > 0) {
                rest[creature]--;
            }
            changed = true;
        }
        if (lives && living.add(id)) {
            changed = true;
        }
    }

    /** Whether the wait for the next group is over. */
    private boolean waited(Menu menu, Random random, int passed) {
        // Until as many as can live at once have come, groups do not wait.
        if (made < menu.mostAlive()) {
            wait = NONE;
            return true;
        }
        if (wait == NONE) {
            // Begins only at a look: the next look counts the whole time between two of them.
            if (passed > 0) {
                wait = menu.leastWait() + random.nextInt(menu.mostWait() - menu.leastWait() + 1);
                changed = true;
            }
            return false;
        }
        // The author may have made the wait shorter.
        int left = Math.max(0, Math.min(wait, menu.mostWait()) - passed);
        changed |= left != wait;
        wait = left;
        if (wait > 0) {
            return false;
        }
        wait = NONE;
        return true;
    }

    /** Drops what does not exist now from what is still to come. */
    private void settle(Menu menu) {
        int size = size(menu);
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
        roll(menu, random);
    }

    /** Rolls how many of each creature of the chosen group come. */
    private void roll(Menu menu, Random random) {
        rest = new int[menu.creatures(group)];
        for (int i = 0; i < rest.length; i++) {
            if (menu.exists(group, i)) {
                int least = menu.least(group, i);
                rest[i] = least + random.nextInt(menu.most(group, i) - least + 1);
            }
        }
    }

    /** Lets only the first so many of the chosen group come. */
    private void cut(int room) {
        int left = room;
        for (int i = 0; i < rest.length; i++) {
            rest[i] = Math.min(rest[i], left);
            left -= rest[i];
        }
    }
}
