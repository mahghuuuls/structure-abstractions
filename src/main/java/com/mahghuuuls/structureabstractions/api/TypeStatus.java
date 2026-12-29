package com.mahghuuuls.structureabstractions.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Whether the library can place a structure type. Immutable: it says how things were when it was asked.
 * <p>
 * For a type that a mod registers, the answer is the same as long as the game runs. A type from a
 * structure file can be disabled in one world and enabled in the next, because its loot tables can
 * be missing there. So ask again for each world, once its server has started (for example in
 * {@code FMLServerStartedEvent}). An answer from before that knows only the files, not the world.
 */
public final class TypeStatus {

    public enum State {
        /** Nothing registered a type of that id: no mod, and no structure file on the server. */
        NOT_REGISTERED,
        /** The type was loaded without a problem, and the world of the running server has the loot tables it names. */
        ENABLED,
        /** The type has a problem, so no new structure of it is placed; see {@link TypeStatus#reasons()}. */
        DISABLED
    }

    private final State state;
    private final List<String> reasons;
    @Nullable
    private final StructureTypeSpec.PlacementMode kind;
    @Nullable
    private final String tooBigForRequest;
    private final int largestSize;

    private TypeStatus(State state, List<String> reasons, @Nullable StructureTypeSpec.PlacementMode kind, @Nullable String tooBigForRequest, int largestSize) {
        this.largestSize = largestSize;
        this.kind = kind;
        this.state = state;
        this.tooBigForRequest = tooBigForRequest;
        this.reasons = Collections.unmodifiableList(new ArrayList<>(reasons));
    }

    /** Made by the library. */
    public static TypeStatus notRegistered() {
        return new TypeStatus(State.NOT_REGISTERED, Collections.<String>emptyList(), null, null, 0);
    }

    /** As {@link #registered(List, StructureTypeSpec.PlacementMode, String)}, without a placement mode. */
    public static TypeStatus registered(List<String> problems, @Nullable String tooBigForRequest) {
        return registered(problems, null, tooBigForRequest);
    }

    /** As {@link #registered(List, StructureTypeSpec.PlacementMode, String, int)}, without a size. */
    public static TypeStatus registered(List<String> problems, @Nullable StructureTypeSpec.PlacementMode kind, @Nullable String tooBigForRequest) {
        return registered(problems, kind, tooBigForRequest, 0);
    }

    /** Made by the library, from the problems it found, the type's placement mode, what is too big for a request and its largest size. */
    public static TypeStatus registered(List<String> problems, @Nullable StructureTypeSpec.PlacementMode kind, @Nullable String tooBigForRequest, int largestSize) {
        return new TypeStatus(problems.isEmpty() ? State.ENABLED : State.DISABLED, problems, kind, tooBigForRequest, largestSize);
    }

    public State state() {
        return state;
    }

    /** Why the type is disabled, each in one text for people, as in the log (which shortens a long list); empty in the other states. */
    public List<String> reasons() {
        return reasons;
    }

    /** Where the type is placed, so a mod can look for a fitting spot; null when it is not registered or names none. */
    @Nullable
    public StructureTypeSpec.PlacementMode kind() {
        return kind;
    }

    /**
     * Which templates of the type are too big for a placement request, with their size and the
     * limit, in one text for people; null when none is. A request that would use such a template
     * is rejected with {@link RejectionReason#TOO_BIG}; world generation places it as any other.
     * A template named here is too big at every spot. Another one can still be too big at a spot
     * that needs a deep foundation, or a deep fill below an island, because those blocks count too.
     * For a type made of pieces this is said only when the smallest structure it can make is too big.
     */
    @Nullable
    public String tooBigForRequest() {
        return tooBigForRequest;
    }

    /**
     * The longer side of the largest structure the type can make, in columns, with everything its
     * templates change or protect; without a way in and without a soft slope. 0 when the type is not enabled.
     */
    public int largestSize() {
        return largestSize;
    }

    @Override
    public String toString() {
        return reasons.isEmpty() ? state.toString() : state + " (" + String.join("; ", reasons) + ")";
    }
}
