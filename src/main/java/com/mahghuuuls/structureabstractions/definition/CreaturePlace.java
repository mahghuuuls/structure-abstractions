package com.mahghuuuls.structureabstractions.definition;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

/**
 * A named position and horizontal facing where creatures arrive, in template positions as declared
 * or moved with its piece. What arrives there is asked from {@link CreatureContents}. Immutable.
 */
public final class CreaturePlace {

    private final String name;
    private final int x;
    private final int y;
    private final int z;
    private final int facingIndex;
    @Nullable
    private final CreatureSet declared;

    /**
     * @param facingIndex horizontal facing in Minecraft's order: south 0, west 1, north 2, east 3
     * @param declared    the creatures its file gives it, or null when code must give them
     */
    public CreaturePlace(String name, int x, int y, int z, int facingIndex, @Nullable CreatureSet declared) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.facingIndex = facingIndex;
        this.declared = declared;
    }

    /** This place under a name and where the transform puts it. */
    CreaturePlace moved(String as, TemplateTransform to) {
        return new CreaturePlace(as, to.worldX(x, z), to.worldY(y), to.worldZ(x, z), to.facing(facingIndex), declared);
    }

    public String name() {
        return name;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int facingIndex() {
        return facingIndex;
    }

    /** What its file says about its creatures, not checked against the game, or null when it says nothing. */
    @Nullable
    public CreatureSet declared() {
        return declared;
    }

    /** The place, as text for people. */
    @Override
    public String toString() {
        return name + " at " + x + "," + y + "," + z + " facing " + Marker.FACING_NAMES.get(facingIndex) + ": "
                + (declared == null ? "its creatures must come from the code of a mod" : declared);
    }
}
