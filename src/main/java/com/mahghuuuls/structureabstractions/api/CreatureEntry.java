package com.mahghuuuls.structureabstractions.api;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/**
 * One kind of creature in a group of a {@link CreatureSet}: which one, how many, and what makes it
 * different from others of its kind. Immutable; each method gives a changed copy.
 */
public final class CreatureEntry {

    private final ResourceLocation id;
    private final int least;
    private final int most;
    @Nullable
    private final String data;
    private final boolean optional;
    private final boolean extras;

    private CreatureEntry(ResourceLocation id, int least, int most, @Nullable String data, boolean optional, boolean extras) {
        this.id = Objects.requireNonNull(id, "id");
        this.least = least;
        this.most = most;
        this.data = data;
        this.optional = optional;
        this.extras = extras;
    }

    /** One creature with this id, as {@code /summon} names it. */
    public static CreatureEntry of(ResourceLocation id) {
        return new CreatureEntry(id, 1, 1, null, false, true);
    }

    /** So many of it. */
    public CreatureEntry count(int number) {
        return count(number, number);
    }

    /** A random number of it, each number equally often. */
    public CreatureEntry count(int least, int most) {
        return new CreatureEntry(id, least, most, data, optional, extras);
    }

    /**
     * Its data, in the form that {@code /summon} takes, such as {@code {CustomName:"Guard"}}.
     * Values that belong to one single creature or spot, such as its position, are left out.
     */
    public CreatureEntry data(String text) {
        return new CreatureEntry(id, least, most, text, optional, extras);
    }

    /** Only this creature is left out when no mod registers its id or that of a rider in its data; without this the structure type is disabled. */
    public CreatureEntry optional() {
        return new CreatureEntry(id, least, most, data, true, extras);
    }

    /**
     * It does not get what the game gives a creature of its kind at random, such as the bow of a
     * skeleton or a zombie's sword; it has what its data says.
     */
    public CreatureEntry withoutExtras() {
        return new CreatureEntry(id, least, most, data, optional, false);
    }

    public ResourceLocation id() {
        return id;
    }

    public int least() {
        return least;
    }

    public int most() {
        return most;
    }

    /** The data as its author wrote it, or null. */
    @Nullable
    public String dataText() {
        return data;
    }

    public boolean isOptional() {
        return optional;
    }

    /** Whether it gets the random start of its kind. */
    public boolean hasExtras() {
        return extras;
    }

    /** The creature, as text for people. */
    @Override
    public String toString() {
        return (least == most ? "" + least : least + " to " + most) + " " + id + (data == null ? "" : " with data") + (optional ? " if its mod is there" : "")
                + (extras ? "" : " without random extras");
    }
}
