package com.mahghuuuls.structureabstractions.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

/** The answer to a placement request or to a lookup of its key, as things stood when it was given. Immutable. */
public final class PlacementAnswer {

    /**
     * What an answer says. A later version may add a status, so treat one you do not know as "not
     * completed".
     */
    public enum Status {
        /** The structure is finished; the answer has its placement and markers. The key is used. */
        COMPLETED(true),
        /** The build started and stopped for the reason in the text. The key is used; an operator can resolve the placement. */
        SUSPENDED(true),
        /**
         * A build started under the key and the library cannot tell that it finished, as after a
         * crash; or it cannot read its saved keys at all, and then nothing is built. Treat the key
         * as used.
         */
        UNRESOLVED(true),
        /** Only for a lookup: no build ever started under the key. */
        NOT_FOUND(false),
        /** A placement rule refused the spot, see {@link PlacementAnswer#rejectionReason()}. Nothing changed and the key is free. */
        REJECTED(false),
        /**
         * A needed chunk is not loaded or not decorated, see {@link PlacementAnswer#requiredChunks()},
         * or the game is decorating land at this moment. Nothing changed and the key is free.
         */
        NOT_READY(false),
        /** The request cannot be answered, for the reason in the text. Nothing changed and the key is free. */
        ERROR(false);

        private final boolean keyUsed;

        Status(boolean keyUsed) {
            this.keyUsed = keyUsed;
        }

        /**
         * True when a request with this key builds nothing. It stays so for the key, except for
         * {@link #UNRESOLVED} without a {@link PlacementAnswer#placement()}: then the saved keys could
         * not be read, and every key answers this until an operator puts the file right.
         */
        public boolean keyUsed() {
            return keyUsed;
        }

        /** Lower-case name for people, such as {@code not ready}. */
        public String displayName() {
            return name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
    }

    private final Status status;
    private final String text;
    @Nullable
    private final RejectionReason rejectionReason;
    @Nullable
    private final RequiredChunks requiredChunks;
    @Nullable
    private final PlacementView placement;
    private final List<MarkerPosition> markers;

    private PlacementAnswer(Status status, String text, @Nullable RejectionReason rejectionReason, @Nullable RequiredChunks requiredChunks,
                            @Nullable PlacementView placement, List<MarkerPosition> markers) {
        this.status = status;
        this.text = text;
        this.rejectionReason = rejectionReason;
        this.requiredChunks = requiredChunks;
        this.placement = placement;
        this.markers = Collections.unmodifiableList(new ArrayList<>(markers));
    }

    /** An answer that has only a text. Made by the library. */
    public static PlacementAnswer of(Status status, String text) {
        return new PlacementAnswer(status, text, null, null, null, Collections.<MarkerPosition>emptyList());
    }

    /** Made by the library. */
    public static PlacementAnswer rejected(RejectionReason reason, String text) {
        return new PlacementAnswer(Status.REJECTED, text, reason, null, null, Collections.<MarkerPosition>emptyList());
    }

    /** Made by the library. */
    public static PlacementAnswer notReady(RequiredChunks needed, String text) {
        return new PlacementAnswer(Status.NOT_READY, text, null, needed, null, Collections.<MarkerPosition>emptyList());
    }

    /** An answer about a placement that was started. Made by the library. */
    public static PlacementAnswer about(Status status, String text, PlacementView placement, List<MarkerPosition> markers) {
        return new PlacementAnswer(status, text, null, null, placement, markers);
    }

    public Status status() {
        return status;
    }

    /** Why, in words for a log or an operator. Its wording may change; decide by {@link #status()}. */
    public String text() {
        return text;
    }

    /** The rule that refused the spot; only for {@link Status#REJECTED}, otherwise null. */
    @Nullable
    public RejectionReason rejectionReason() {
        return rejectionReason;
    }

    /** Every chunk the request needs; only for {@link Status#NOT_READY}, otherwise null. */
    @Nullable
    public RequiredChunks requiredChunks() {
        return requiredChunks;
    }

    /** The placement started under the key as it was at the time of the answer, or null when there is none or it cannot be read. */
    @Nullable
    public PlacementView placement() {
        return placement;
    }

    /** The markers in world positions, as they were at completion; empty unless the status is {@link Status#COMPLETED}. */
    public List<MarkerPosition> markers() {
        return markers;
    }

    @Override
    public String toString() {
        return status.displayName() + ": " + text;
    }
}
