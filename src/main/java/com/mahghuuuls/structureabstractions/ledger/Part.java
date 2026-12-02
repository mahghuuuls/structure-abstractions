package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * One part of a placement: what the placement writes inside one population area, the columns
 * one chunk's population may write into ({@link Box#populationAreaMin}); the part is named by that
 * chunk. Only the ledger changes a part's state.
 */
public final class Part {

    private final int chunkX;
    private final int chunkZ;
    private PartState state;
    private String change = "";

    Part(int chunkX, int chunkZ, PartState state) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.state = state;
    }

    /** The chunk whose population writes this part. */
    public int chunkX() {
        return chunkX;
    }

    /** The chunk whose population writes this part. */
    public int chunkZ() {
        return chunkZ;
    }

    public PartState state() {
        return state;
    }

    void setState(PartState state) {
        this.state = state;
    }

    /**
     * The first change a player or an explosion made in the placement's reserved space inside
     * this part's population area while the part was pending, as a short text; empty when none.
     */
    public String change() {
        return change;
    }

    void setChange(String change) {
        this.change = change == null ? "" : change;
    }

    /** One number per population area, for maps keyed by area. */
    public static long areaKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }

    /** The columns of the part's population area, at every height. */
    public Box area() {
        int x = Box.populationAreaMin(chunkX);
        int z = Box.populationAreaMin(chunkZ);
        return Box.between(x, 0, z, x + Box.POPULATION_AREA_SIZE - 1, 255, z + Box.POPULATION_AREA_SIZE - 1);
    }

    /**
     * The one part of a placement built in one step, named by the population area of the written
     * space's lowest corner. A placement of world generation lies inside that area; a test
     * placement may reach beyond it.
     */
    static Part whole(VolumeSet written, PartState state) {
        Box b = written.bounds();
        return new Part(Box.populationAreaChunk(b.minX()), Box.populationAreaChunk(b.minZ()), state);
    }

    /**
     * One pending part for every population area the written space meets, ordered by chunk x
     * then chunk z, for a placement built in parts; none for an empty space.
     */
    static List<Part> covering(VolumeSet written) {
        List<Part> parts = new ArrayList<>();
        if (written.isEmpty()) {
            return parts;
        }
        Box b = written.bounds();
        for (int cx = Box.populationAreaChunk(b.minX()); cx <= Box.populationAreaChunk(b.maxX()); cx++) {
            for (int cz = Box.populationAreaChunk(b.minZ()); cz <= Box.populationAreaChunk(b.maxZ()); cz++) {
                Part p = new Part(cx, cz, PartState.PENDING);
                Box area = p.area();
                if (written.intersects(Box.between(area.minX(), b.minY(), area.minZ(), area.maxX(), b.maxY(), area.maxZ()))) {
                    parts.add(p);
                }
            }
        }
        return parts;
    }

    @Override
    public String toString() {
        return "part " + chunkX + " " + chunkZ + " " + state.name().toLowerCase(java.util.Locale.ROOT);
    }
}
