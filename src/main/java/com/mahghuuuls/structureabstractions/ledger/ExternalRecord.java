package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * The saved decision for one external structure, under its adapter and key. A structure that
 * was allowed to generate keeps its envelope and entrance approaches as an external
 * reservation; a cancelled one keeps only the decision, so a later call with the same key gets
 * the same answer.
 */
public final class ExternalRecord {

    private final String adapter;
    private final String key;
    private final ExternalStructureGate.Decision decision;
    private final Box envelope;
    private final List<Box> entrances;

    ExternalRecord(String adapter, String key, ExternalStructureGate.Decision decision, Box envelope, List<Box> entrances) {
        this.adapter = adapter;
        this.key = key;
        this.decision = decision;
        this.envelope = envelope;
        this.entrances = Collections.unmodifiableList(new ArrayList<>(entrances));
    }

    public String adapter() {
        return adapter;
    }

    public String key() {
        return key;
    }

    public ExternalStructureGate.Decision decision() {
        return decision;
    }

    /** The space the external structure may write in. */
    public Box envelope() {
        return envelope;
    }

    /** Known entrance approaches that library placements must leave free; often none. */
    public List<Box> entrances() {
        return entrances;
    }

    /** True for a structure allowed to generate, which library candidates must keep away from. */
    public boolean holdsSpace() {
        return decision == ExternalStructureGate.Decision.PROCEED;
    }

    /** The envelope and the entrance approaches together. */
    Box bounds() {
        Box b = envelope;
        for (Box e : entrances) {
            b = b.union(e);
        }
        return b;
    }

    /**
     * True when the given space keeps too little room from this structure: fewer empty columns
     * than the margin between it and the envelope, at any height, or it meets an entrance approach.
     */
    boolean tooClose(VolumeSet space, int margin) {
        if (envelopeTooClose(space, margin)) {
            return true;
        }
        for (Box e : entrances) {
            if (space.intersects(e)) {
                return true;
            }
        }
        return false;
    }

    /** True when the given space keeps fewer empty columns than the margin from the envelope, at any height. */
    boolean envelopeTooClose(VolumeSet space, int margin) {
        return space.horizontalGap(VolumeSet.of(envelope)) < margin;
    }

    /** The identity under which the decision is saved: adapter and key together. */
    static String id(String adapter, String key) {
        return adapter + " " + key;
    }
}
