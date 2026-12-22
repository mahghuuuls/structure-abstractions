package com.mahghuuuls.structureabstractions.geometry;

/**
 * Where a rotated template sits in the world. This is the one place that turns template
 * positions into world positions, so blocks, markers, access volumes and every other declared
 * space land in the same spot. Immutable.
 *
 * <p>Template positions run from 0 to size minus 1 on each axis. The rotation turns the template
 * inside its own footprint so that the rotated footprint again starts at 0, and the anchor is the
 * world block where that rotated footprint's minimum corner (template height 0) lands. Vanilla
 * template placement pivots about its start position instead; it agrees with these positions
 * when started at {@code Template.getZeroPositionWithTransform(anchor, Mirror.NONE, rotation)}.
 */
public final class TemplateTransform {

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final Rotation rotation;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;

    private TemplateTransform(int sizeX, int sizeY, int sizeZ, Rotation rotation, int anchorX, int anchorY, int anchorZ) {
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.rotation = rotation;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
    }

    /**
     * @param sizeX    template width in blocks, at least 1
     * @param sizeY    template height in blocks, at least 1
     * @param sizeZ    template length in blocks, at least 1
     * @param rotation the rotation to apply
     * @param anchorX  world X of the rotated footprint's minimum corner
     * @param anchorY  world Y of template height 0
     * @param anchorZ  world Z of the rotated footprint's minimum corner
     */
    public static TemplateTransform of(int sizeX, int sizeY, int sizeZ, Rotation rotation, int anchorX, int anchorY, int anchorZ) {
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1) {
            throw new IllegalArgumentException("template size must be at least 1 in every axis");
        }
        if (rotation == null) {
            throw new IllegalArgumentException("rotation is required");
        }
        return new TemplateTransform(sizeX, sizeY, sizeZ, rotation, anchorX, anchorY, anchorZ);
    }

    /** The same template and rotation with its footprint's minimum corner at the world origin. */
    public static TemplateTransform atOrigin(int sizeX, int sizeY, int sizeZ, Rotation rotation) {
        return of(sizeX, sizeY, sizeZ, rotation, 0, 0, 0);
    }

    public Rotation rotation() {
        return rotation;
    }

    /** Width (X) of the rotated footprint. */
    public int rotatedSizeX() {
        return rotation.rotatedSizeX(sizeX, sizeZ);
    }

    /** Length (Z) of the rotated footprint. */
    public int rotatedSizeZ() {
        return rotation.rotatedSizeZ(sizeX, sizeZ);
    }

    /** The world box the whole rotated template occupies. */
    public Box footprint() {
        return Box.ofSize(anchorX, anchorY, anchorZ, rotatedSizeX(), sizeY, rotatedSizeZ());
    }

    public int worldX(int x, int z) {
        return anchorX + rotation.rotateX(x, z, sizeX, sizeZ);
    }

    public int worldY(int y) {
        return anchorY + y;
    }

    public int worldZ(int x, int z) {
        return anchorZ + rotation.rotateZ(x, z, sizeX, sizeZ);
    }

    /** A box of template positions as a world box. */
    public Box toWorld(Box templateBox) {
        return rotation.rotate(templateBox, sizeX, sizeZ).offset(anchorX, anchorY, anchorZ);
    }

    /** The template positions of a world box, the way back of {@link #toWorld(Box)}; it may reach outside the template. */
    public Box toTemplate(Box worldBox) {
        return Rotation.byQuarterTurns(-rotation.quarterTurns()).rotate(worldBox.offset(-anchorX, -anchorY, -anchorZ), rotatedSizeX(), rotatedSizeZ());
    }

    /** A volume set of template positions as a world volume set. */
    public VolumeSet toWorld(VolumeSet templateVolumes) {
        Box[] turned = new Box[templateVolumes.boxes().size()];
        for (int i = 0; i < turned.length; i++) {
            turned[i] = toWorld(templateVolumes.boxes().get(i));
        }
        return VolumeSet.of(turned);
    }

    /**
     * A horizontal facing of the template as a world facing. Indexes follow Minecraft's
     * horizontal order: south 0, west 1, north 2, east 3.
     */
    public int facing(int templateFacingIndex) {
        if (templateFacingIndex < 0 || templateFacingIndex > 3) {
            throw new IllegalArgumentException("horizontal facing index must be 0 to 3");
        }
        return rotation.rotateHorizontalIndex(templateFacingIndex);
    }
}
