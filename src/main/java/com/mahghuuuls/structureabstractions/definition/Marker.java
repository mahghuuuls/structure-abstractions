package com.mahghuuuls.structureabstractions.definition;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A named position and horizontal facing: in template positions as declared, or turned and
 * relative to the anchor in a {@link TemplateView}. Immutable.
 */
public final class Marker {

    /** Facing names in Minecraft's order, the index of each being its facing index. */
    public static final List<String> FACING_NAMES = Collections.unmodifiableList(Arrays.asList("south", "west", "north", "east"));

    /** The facing index of a name such as {@code north}, in any case, or -1 when it is not a horizontal facing. */
    public static int facingIndexOf(String name) {
        return FACING_NAMES.indexOf(name.toLowerCase(Locale.ROOT));
    }

    private final String name;
    private final int x;
    private final int y;
    private final int z;
    private final int facingIndex;

    /**
     * @param facingIndex horizontal facing in Minecraft's order: south 0, west 1, north 2, east 3
     */
    public Marker(String name, int x, int y, int z, int facingIndex) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.facingIndex = facingIndex;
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

    /** The facing as a name: south, west, north or east. */
    public String facingName() {
        return FACING_NAMES.get(facingIndex);
    }
}
