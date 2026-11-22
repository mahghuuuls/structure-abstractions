package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

/**
 * The placements of one dimension and the only owner of their reserved space. {@link #reserve}
 * checks a candidate against every recorded placement and records it in the same step, so no
 * caller can check and then forget to record. All calls run on the server thread.
 */
public final class PlacementLedger {

    /** Hands out placement ids, unique within the save. */
    public interface IdSource {
        long next();

        /** Makes sure later ids are higher than an id already in use. */
        void keepAbove(long usedId);
    }

    private static final int REGION_SHIFT = 9; // 512 by 512 block regions

    private final int dimension;
    private final IdSource ids;
    private final Runnable changed;
    private final Map<Long, Placement> placements = new LinkedHashMap<>();
    private final Map<Long, List<Placement>> regions = new HashMap<>();

    /**
     * @param changed called after every change, so the owner can mark its saved data dirty
     */
    public PlacementLedger(int dimension, IdSource ids, Runnable changed) {
        this.dimension = dimension;
        this.ids = ids;
        this.changed = changed;
    }

    public int dimension() {
        return dimension;
    }

    /**
     * Reserves the candidate's space when nothing recorded is in the way, and records it as a new
     * approved placement. Otherwise records nothing and returns the reason.
     */
    public ReserveResult reserve(Candidate candidate) {
        if (candidate.dimension != dimension) {
            throw new IllegalArgumentException("candidate for dimension " + candidate.dimension + " given to the ledger of " + dimension);
        }
        VolumeSet occupied = candidate.occupied();
        VolumeSet protectedSpace = VolumeSet.of(candidate.accessRoutes).union(candidate.accessSupport);
        for (Placement other : nearby(occupied.union(protectedSpace).bounds())) {
            if (!other.holdsSpace()) {
                continue;
            }
            if (occupied.intersects(other.everything()) || protectedSpace.intersects(other.structureSpace().union(other.terrainChangeSpace()))) {
                return ReserveResult.refused(RejectionReason.RESERVED);
            }
        }
        Placement placement = new Placement(ids.next(), candidate.type, candidate.template, dimension,
                candidate.anchorX, candidate.anchorY, candidate.anchorZ, candidate.rotation,
                candidate.structureSpace, candidate.terrainChangeSpace, candidate.accessRoutes, candidate.accessSupport,
                candidate.test, PlacementState.APPROVED, "");
        add(placement);
        changed.run();
        return ReserveResult.reserved(placement);
    }

    /** Moves a placement to a new state. */
    public void setState(Placement placement, PlacementState state, String reason) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        placement.setState(state, reason);
        changed.run();
    }

    @Nullable
    public Placement get(long id) {
        return placements.get(id);
    }

    /** Every placement in this dimension, in the order they were recorded. */
    public Collection<Placement> all() {
        return Collections.unmodifiableCollection(placements.values());
    }

    /** Placements of one structure type, in the order they were recorded. */
    public List<Placement> ofType(ResourceLocation type) {
        List<Placement> result = new ArrayList<>();
        for (Placement p : placements.values()) {
            if (p.structureType().equals(type)) {
                result.add(p);
            }
        }
        return result;
    }

    /** Placements whose occupied, changed or protected space contains the block. */
    public List<Placement> at(int x, int y, int z) {
        List<Placement> result = new ArrayList<>();
        Box block = Box.between(x, y, z, x, y, z);
        for (Placement p : nearby(block)) {
            if (p.everything().intersects(block)) {
                result.add(p);
            }
        }
        return result;
    }

    /** Adds a placement read from saved data. */
    void restore(Placement placement) {
        add(placement);
    }

    private void add(Placement placement) {
        placements.put(placement.id(), placement);
        for (long key : regionKeys(placement.everything().bounds())) {
            regions.computeIfAbsent(key, k -> new ArrayList<>()).add(placement);
        }
    }

    private Collection<Placement> nearby(Box area) {
        Set<Placement> result = new LinkedHashSet<>();
        for (long key : regionKeys(area)) {
            List<Placement> list = regions.get(key);
            if (list != null) {
                result.addAll(list);
            }
        }
        return result;
    }

    private static List<Long> regionKeys(Box box) {
        List<Long> keys = new ArrayList<>();
        for (int rx = box.minX() >> REGION_SHIFT; rx <= box.maxX() >> REGION_SHIFT; rx++) {
            for (int rz = box.minZ() >> REGION_SHIFT; rz <= box.maxZ() >> REGION_SHIFT; rz++) {
                keys.add(((long) rx << 32) ^ (rz & 0xFFFFFFFFL));
            }
        }
        return keys;
    }
}
