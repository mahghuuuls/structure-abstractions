package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mahghuuuls.structureabstractions.definition.Marker;

/**
 * What a placement made on a mod's request keeps besides the placement itself: its key, where its
 * markers are in the world, and what is known about whether its build finished. The markers are
 * kept so they can be told without the template, which a pack maker may change later. Only the
 * ledger package changes it.
 */
public final class RequestRecord {

    private final String key;
    private final List<Marker> markers;
    /** The saved world was found to hold the finished build. Saved. Nothing sets it yet, so after a restart no build is sure. */
    private boolean proven;
    /** The build finished while this server runs. Never saved: after a restart only proof counts. */
    private boolean completedThisRun;
    private boolean unresolved;
    private String reasonBeforeRelease = "";

    /** @param markers the template's markers, turned and in world positions */
    RequestRecord(String key, List<Marker> markers) {
        this.key = key;
        this.markers = Collections.unmodifiableList(new ArrayList<>(markers));
    }

    /** The key the asking mod gave, used once per dimension of the save. */
    public String key() {
        return key;
    }

    /** The markers in world positions, as they are at completion. */
    public List<Marker> markers() {
        return markers;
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

    void completed() {
        completedThisRun = true;
        unresolved = false;
    }

    void notProven() {
        proven = false;
        unresolved = true;
    }

    void released(String reason) {
        reasonBeforeRelease = reason;
    }

    /** Sets what a saved record says. */
    void restore(boolean savedProven, boolean savedUnresolved, String savedReasonBeforeRelease) {
        proven = savedProven;
        unresolved = savedUnresolved;
        reasonBeforeRelease = savedReasonBeforeRelease;
    }
}
