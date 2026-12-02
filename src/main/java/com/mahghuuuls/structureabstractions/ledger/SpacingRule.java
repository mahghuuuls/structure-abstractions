package com.mahghuuuls.structureabstractions.ledger;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * How far a placement keeps other placements away, as its structure type declared it when the
 * placement was made: the clearance in empty columns, its spacing group, and the groups it lets
 * share its columns. Kept with each placement, so the rule still holds when the type's
 * definition is missing. Immutable.
 */
public final class SpacingRule {

    private final int clearance;
    @Nullable
    private final String group;
    private final Set<String> sharesColumnsWith;

    private SpacingRule(int clearance, @Nullable String group, Set<String> sharesColumnsWith) {
        if (clearance < 0) {
            throw new IllegalArgumentException("clearance must not be negative");
        }
        this.clearance = clearance;
        this.group = group;
        this.sharesColumnsWith = Collections.unmodifiableSet(new LinkedHashSet<>(sharesColumnsWith));
    }

    /**
     * @param clearance         empty columns required between this placement and any other
     * @param group             spacing group name, or null for none
     * @param sharesColumnsWith spacing groups whose placements may share this placement's columns
     */
    public static SpacingRule of(int clearance, @Nullable String group, Set<String> sharesColumnsWith) {
        return new SpacingRule(clearance, group, sharesColumnsWith);
    }

    public int clearance() {
        return clearance;
    }

    @Nullable
    public String group() {
        return group;
    }

    public Set<String> sharesColumnsWith() {
        return sharesColumnsWith;
    }

    /** When two rules require different clearances, the larger applies (REQ-023). */
    int clearanceWith(SpacingRule other) {
        return Math.max(clearance, other.clearance);
    }

    /**
     * True when the two placements' groups allow them to share columns: each is in a spacing
     * group and each lets the other's group share its columns. An exception exists only when both
     * sides declare it, so no structure type can impose sharing on another. The ledger applies it
     * only where the two really stand over common columns.
     */
    public boolean mayShareColumnsWith(SpacingRule other) {
        return group != null && other.group != null && sharesColumnsWith.contains(other.group) && other.sharesColumnsWith.contains(group);
    }

    /**
     * True when two structure spaces with these rules are too close: fewer empty columns between
     * them than the larger of the two clearances, at any height. Spaces over common columns are
     * not too close when both sides let the other's group share their columns. The one spacing
     * rule of the ledger and of the ranking of large candidates.
     */
    public boolean tooClose(VolumeSet space, SpacingRule other, VolumeSet otherSpace) {
        if (mayShareColumnsWith(other) && space.sharesColumnsWith(otherSpace)) {
            return false;
        }
        return space.horizontalGap(otherSpace) < clearanceWith(other);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SpacingRule)) {
            return false;
        }
        SpacingRule r = (SpacingRule) o;
        return clearance == r.clearance && Objects.equals(group, r.group) && sharesColumnsWith.equals(r.sharesColumnsWith);
    }

    @Override
    public int hashCode() {
        return Objects.hash(clearance, group, sharesColumnsWith);
    }

    @Override
    public String toString() {
        return "clearance " + clearance + (group == null ? "" : ", group " + group)
                + (sharesColumnsWith.isEmpty() ? "" : ", shares columns with " + sharesColumnsWith);
    }
}
