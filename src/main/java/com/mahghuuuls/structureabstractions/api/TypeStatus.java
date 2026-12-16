package com.mahghuuuls.structureabstractions.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Whether the library can place a structure type. It does not change while the game runs. Immutable. */
public final class TypeStatus {

    public enum State {
        /** No mod registered a type of that id. */
        NOT_REGISTERED,
        /** The type was loaded without a problem. */
        ENABLED,
        /** The type has a problem, so it is never placed; see {@link TypeStatus#reasons()}. */
        DISABLED
    }

    private final State state;
    private final List<String> reasons;

    private TypeStatus(State state, List<String> reasons) {
        this.state = state;
        this.reasons = Collections.unmodifiableList(new ArrayList<>(reasons));
    }

    /** Made by the library. */
    public static TypeStatus notRegistered() {
        return new TypeStatus(State.NOT_REGISTERED, Collections.<String>emptyList());
    }

    /** Made by the library, from the problems it found. */
    public static TypeStatus registered(List<String> problems) {
        return new TypeStatus(problems.isEmpty() ? State.ENABLED : State.DISABLED, problems);
    }

    public State state() {
        return state;
    }

    /** Why the type is disabled, each in one text for people, as in the log (which shortens a long list); empty in the other states. */
    public List<String> reasons() {
        return reasons;
    }

    @Override
    public String toString() {
        return reasons.isEmpty() ? state.toString() : state + " (" + String.join("; ", reasons) + ")";
    }
}
