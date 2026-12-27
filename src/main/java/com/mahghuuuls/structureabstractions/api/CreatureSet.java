package com.mahghuuuls.structureabstractions.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What belongs to a creature place: its groups of creatures, of which one is chosen at random for
 * each arrival, and whether they come once or again and again. Immutable.
 */
public final class CreatureSet {

    /** The total of a place that never ends. */
    public static final int NO_END = Integer.MAX_VALUE;
    public static final int DEFAULT_MOST_ALIVE = 4;
    /** The shortest time between two arrivals, in seconds. */
    public static final int DEFAULT_LEAST_WAIT = 10;
    /** The longest time between two arrivals, in seconds. */
    public static final int DEFAULT_MOST_WAIT = 40;
    /** How near a player must be, in blocks. */
    public static final int DEFAULT_DISTANCE = 32;
    /** How far from the place a creature may arrive, in blocks. */
    public static final int DEFAULT_SPREAD = 2;

    /** Creatures that arrive together. */
    public static final class Group {
        private final int weight;
        private final List<CreatureEntry> creatures;

        private Group(int weight, List<CreatureEntry> creatures) {
            this.weight = weight;
            this.creatures = Collections.unmodifiableList(new ArrayList<>(creatures));
        }

        /** How often it is chosen, against the weights of the other groups. */
        public int weight() {
            return weight;
        }

        public List<CreatureEntry> creatures() {
            return creatures;
        }

        /** The group, as text for people. */
        @Override
        public String toString() {
            StringBuilder text = new StringBuilder();
            for (CreatureEntry c : creatures) {
                text.append(text.length() == 0 ? "" : " and ").append(c);
            }
            return text.toString();
        }
    }

    private final boolean returns;
    private final int total;
    private final int mostAlive;
    private final int leastWait;
    private final int mostWait;
    private final int distance;
    private final int spread;
    private final List<Group> groups;

    private CreatureSet(Builder b) {
        returns = b.returns;
        total = b.total;
        mostAlive = b.mostAlive;
        leastWait = b.leastWait;
        mostWait = b.mostWait;
        distance = b.distance;
        spread = b.spread;
        groups = Collections.unmodifiableList(new ArrayList<>(b.groups));
    }

    /** One group comes, one time, and never again. */
    public static Builder once() {
        return new Builder(false, 0);
    }

    /** Creatures come again until so many were made; {@link #NO_END} is the same as {@link #withoutEnd()}. */
    public static Builder returning(int total) {
        return new Builder(true, total);
    }

    /** Creatures come again without an end. */
    public static Builder withoutEnd() {
        return returning(NO_END);
    }

    /** Whether creatures come again and again. */
    public boolean returns() {
        return returns;
    }

    /** How many are made in all when they come again and again, or {@link #NO_END}. */
    public int total() {
        return total;
    }

    /** How many of them may live at the same time when they come again and again. */
    public int mostAlive() {
        return mostAlive;
    }

    /** The shortest time between two arrivals, in seconds. */
    public int leastWait() {
        return leastWait;
    }

    /** The longest time between two arrivals, in seconds. */
    public int mostWait() {
        return mostWait;
    }

    /** How near a player must be, in blocks. */
    public int distance() {
        return distance;
    }

    /** How far from the place a creature may arrive, in blocks. */
    public int spread() {
        return spread;
    }

    public List<Group> groups() {
        return groups;
    }

    /** The set, as text for people. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        if (returns) {
            text.append(total == NO_END ? "without an end" : total + " in total").append(", at most ").append(mostAlive).append(" alive, a wait of ")
                    .append(leastWait).append(" to ").append(mostWait).append(" seconds");
        } else {
            text.append("once");
        }
        text.append(", player within ").append(distance).append(", spread ").append(spread).append(": ");
        for (int i = 0; i < groups.size(); i++) {
            text.append(i == 0 ? "" : ", or ").append(groups.get(i)).append(groups.size() == 1 ? "" : " (weight " + groups.get(i).weight() + ")");
        }
        return text.toString();
    }

    /** Collects a set. Its values are checked when the structure type is loaded. */
    public static final class Builder {
        private final boolean returns;
        private final int total;
        private int mostAlive = DEFAULT_MOST_ALIVE;
        private int leastWait = DEFAULT_LEAST_WAIT;
        private int mostWait = DEFAULT_MOST_WAIT;
        private int distance = DEFAULT_DISTANCE;
        private int spread = DEFAULT_SPREAD;
        private final List<Group> groups = new ArrayList<>();

        private Builder(boolean returns, int total) {
            this.returns = returns;
            this.total = total;
        }

        /** How many may live at the same time; only for creatures that come again. */
        public Builder mostAlive(int number) {
            mostAlive = number;
            return this;
        }

        /** The time between two arrivals, random between these seconds, 1 to 1,000,000; only for creatures that come again. */
        public Builder wait(int leastSeconds, int mostSeconds) {
            leastWait = leastSeconds;
            mostWait = mostSeconds;
            return this;
        }

        /** How near a player must be, 1 to 128 blocks. */
        public Builder distance(int blocks) {
            distance = blocks;
            return this;
        }

        /** How far from the place a creature may arrive, 0 to 16 blocks. */
        public Builder spread(int blocks) {
            spread = blocks;
            return this;
        }

        /**
         * One more group.
         *
         * @param weight how often it is chosen, against the weights of the other groups
         */
        public Builder group(int weight, CreatureEntry... creatures) {
            groups.add(new Group(weight, Arrays.asList(creatures)));
            return this;
        }

        public CreatureSet build() {
            return new CreatureSet(this);
        }
    }
}
