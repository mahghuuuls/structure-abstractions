package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import com.mahghuuuls.structureabstractions.definition.Marker;

import net.minecraft.util.math.BlockPos;

/**
 * What a placement made on a mod's request keeps besides the placement itself: its key, where its
 * markers are in the world, how far its template reaches, and what is known about whether its build
 * finished. The markers and the reach are kept so they can be told without the template, which a
 * pack maker may change later. Only the ledger package changes it.
 */
public final class RequestRecord {

    private final String key;
    private final List<Marker> markers;
    private final BlockPos highestCorner;
    /** A random number no other build has; see {@link BuildStamps}. */
    private long token;
    /** Chunks on the disk may hold stamps with the token already. */
    private boolean tokenUsed;
    /** The saved world was found to hold the finished build. Saved. */
    private boolean proven;
    /** The build finished while this server runs. Never saved: after a restart only proof counts. */
    private boolean completedThisRun;
    private boolean unresolved;
    private String reasonBeforeRelease = "";

    /**
     * @param markers       the template's markers, turned and in world positions
     * @param highestCorner the maximum corner of the turned template in the world
     */
    RequestRecord(String key, List<Marker> markers, BlockPos highestCorner) {
        this.key = key;
        this.highestCorner = highestCorner;
        this.markers = Collections.unmodifiableList(new ArrayList<>(markers));
        token = ThreadLocalRandom.current().nextLong();
    }

    /** The key the asking mod gave, used once per dimension of the save. */
    public String key() {
        return key;
    }

    /** The markers in world positions, as they are at completion. */
    public List<Marker> markers() {
        return markers;
    }

    /** The maximum corner of the whole turned template in the world; the placement's anchor is its minimum corner. */
    public BlockPos highestCorner() {
        return highestCorner;
    }

    long token() {
        return token;
    }

    /** True when a completed placement really is complete: it finished in this run, or the saved world shows it. */
    public boolean sure() {
        return proven || completedThisRun;
    }

    boolean proven() {
        return proven;
    }

    /** True when the server stopped and nothing shows that the build finished; it stays so until the build is finished. */
    public boolean unresolved() {
        return unresolved;
    }

    /** Why the placement was suspended before an operator released it, or empty. */
    public String reasonBeforeRelease() {
        return reasonBeforeRelease;
    }

    /**
     * Its build finished now. One finished by a retry in a later run gets a new token, so a stamp
     * an earlier build left in a chunk does not count for it.
     */
    void completed() {
        if (tokenUsed) {
            token = ThreadLocalRandom.current().nextLong();
        }
        completedThisRun = true;
        unresolved = false;
    }

    /** The saved world holds the finished build. */
    void foundSaved() {
        proven = true;
        unresolved = false;
    }

    /** The server stopped, and the saved world does not show a finished build. */
    void notProven() {
        unresolved = true;
    }

    void released(String reason) {
        reasonBeforeRelease = reason;
    }

    /** Sets what a saved record says. */
    void restore(long savedToken, boolean savedProven, boolean savedUnresolved, String savedReasonBeforeRelease) {
        token = savedToken;
        tokenUsed = true;
        proven = savedProven;
        unresolved = savedUnresolved;
        reasonBeforeRelease = savedReasonBeforeRelease;
    }
}
