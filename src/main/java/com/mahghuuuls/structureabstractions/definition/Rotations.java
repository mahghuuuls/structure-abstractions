package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.geometry.Rotation;

/**
 * Converts between Minecraft's rotation names, used in the public API and for rotating block
 * states, and the library's rotations, used for positions. Minecraft's counterclockwise quarter
 * turn is the library's three clockwise quarter turns.
 */
public final class Rotations {

    private Rotations() {
    }

    public static Rotation fromMinecraft(net.minecraft.util.Rotation rotation) {
        switch (rotation) {
            case CLOCKWISE_90:
                return Rotation.CLOCKWISE_90;
            case CLOCKWISE_180:
                return Rotation.CLOCKWISE_180;
            case COUNTERCLOCKWISE_90:
                return Rotation.CLOCKWISE_270;
            default:
                return Rotation.NONE;
        }
    }

    public static net.minecraft.util.Rotation toMinecraft(Rotation rotation) {
        switch (rotation) {
            case CLOCKWISE_90:
                return net.minecraft.util.Rotation.CLOCKWISE_90;
            case CLOCKWISE_180:
                return net.minecraft.util.Rotation.CLOCKWISE_180;
            case CLOCKWISE_270:
                return net.minecraft.util.Rotation.COUNTERCLOCKWISE_90;
            default:
                return net.minecraft.util.Rotation.NONE;
        }
    }
}
