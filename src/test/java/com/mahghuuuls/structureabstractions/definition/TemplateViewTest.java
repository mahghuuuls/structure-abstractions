package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

/**
 * The per-rotation views of a template that is 9 wide (x) and 5 long (z), so a turn that swaps or
 * mirrors the wrong axis shows. Expected positions are worked out by hand from the rotation
 * convention (clockwise seen from above, rotated footprint starting at 0): a quarter turn maps
 * (x, z) to (4 - z, x), a half turn to (8 - x, 4 - z), three quarter turns to (z, 8 - x).
 */
class TemplateViewTest {

    private static Template template() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 5; z++) {
                blocks.add(new TemplateBlock(x, 0, z, null, null, false));
            }
        }
        Declarations d = new Declarations(0, VolumeSet.empty(),
                Collections.singletonList(new Marker("loot", 1, 2, 0, 0)), // facing south
                Collections.singletonList(new AccessVolume(Box.between(0, 1, 0, 3, 2, 0), VolumeSet.of(Box.between(0, 0, 0, 3, 0, 0)))),
                VolumeSet.of(Box.between(6, 1, 1, 8, 3, 2)), // clear
                VolumeSet.of(Box.between(0, 0, 4, 0, 0, 4)), // preserve
                VolumeSet.of(Box.between(8, 0, 4, 8, 1, 4))); // declared terrain change
        return new Template(new ResourceLocation("test:view"), 9, 4, 5, blocks, d);
    }

    @Test
    void asBuiltViewKeepsEverything() {
        Template t = template();
        TemplateView v = t.view(Rotation.NONE);
        assertEquals(Box.between(0, 0, 0, 8, 3, 4), v.extent());
        assertEquals(Collections.singletonList(Box.between(0, 1, 0, 3, 2, 0)), v.accessRoutes());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 3, 0, 0)), v.accessSupport());
        assertEquals(VolumeSet.of(Box.between(6, 1, 1, 8, 3, 2)), v.clear());
        assertEquals(VolumeSet.of(Box.between(0, 0, 4, 0, 0, 4)), v.preserve());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 8, 0, 4)), v.structureSpace());
        assertEquals(VolumeSet.of(Box.between(6, 1, 1, 8, 3, 2), Box.between(8, 0, 4, 8, 1, 4)), v.terrainChangeSpace());
        Marker m = v.markers().get(0);
        assertEquals(1, m.x());
        assertEquals(2, m.y());
        assertEquals(0, m.z());
        assertEquals(0, m.facingIndex());
    }

    @Test
    void quarterTurnMovesEverySpaceAndTheMarker() {
        TemplateView v = template().view(Rotation.CLOCKWISE_90);
        assertEquals(Box.between(0, 0, 0, 4, 3, 8), v.extent(), "5 wide and 9 long after a quarter turn");
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 4, 0, 8)), v.structureSpace());
        assertEquals(Collections.singletonList(Box.between(4, 1, 0, 4, 2, 3)), v.accessRoutes());
        assertEquals(VolumeSet.of(Box.between(4, 0, 0, 4, 0, 3)), v.accessSupport());
        assertEquals(VolumeSet.of(Box.between(2, 1, 6, 3, 3, 8)), v.clear());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 0, 0, 0)), v.preserve());
        assertEquals(VolumeSet.of(Box.between(2, 1, 6, 3, 3, 8), Box.between(0, 0, 8, 0, 1, 8)), v.terrainChangeSpace());
        Marker m = v.markers().get(0);
        assertEquals(4, m.x());
        assertEquals(2, m.y());
        assertEquals(1, m.z());
        assertEquals(1, m.facingIndex(), "south turns to west");
        assertEquals("loot", m.name());
    }

    @Test
    void halfAndThreeQuarterTurns() {
        TemplateView half = template().view(Rotation.CLOCKWISE_180);
        assertEquals(Box.between(0, 0, 0, 8, 3, 4), half.extent());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 8, 0, 4)), half.structureSpace());
        assertEquals(Collections.singletonList(Box.between(5, 1, 4, 8, 2, 4)), half.accessRoutes());
        assertEquals(VolumeSet.of(Box.between(5, 0, 4, 8, 0, 4)), half.accessSupport());
        assertEquals(VolumeSet.of(Box.between(0, 1, 2, 2, 3, 3)), half.clear());
        assertEquals(VolumeSet.of(Box.between(8, 0, 0, 8, 0, 0)), half.preserve());
        assertEquals(VolumeSet.of(Box.between(0, 1, 2, 2, 3, 3), Box.between(0, 0, 0, 0, 1, 0)), half.terrainChangeSpace());
        Marker m = half.markers().get(0);
        assertEquals(7, m.x());
        assertEquals(2, m.y());
        assertEquals(4, m.z());
        assertEquals(2, m.facingIndex(), "south turns to north");

        TemplateView three = template().view(Rotation.CLOCKWISE_270);
        assertEquals(Box.between(0, 0, 0, 4, 3, 8), three.extent());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 4, 0, 8)), three.structureSpace());
        assertEquals(Collections.singletonList(Box.between(0, 1, 5, 0, 2, 8)), three.accessRoutes());
        assertEquals(VolumeSet.of(Box.between(0, 0, 5, 0, 0, 8)), three.accessSupport());
        assertEquals(VolumeSet.of(Box.between(1, 1, 0, 2, 3, 2)), three.clear());
        assertEquals(VolumeSet.of(Box.between(4, 0, 8, 4, 0, 8)), three.preserve());
        assertEquals(VolumeSet.of(Box.between(1, 1, 0, 2, 3, 2), Box.between(4, 0, 0, 4, 1, 0)), three.terrainChangeSpace());
        m = three.markers().get(0);
        assertEquals(0, m.x());
        assertEquals(2, m.y());
        assertEquals(7, m.z());
        assertEquals(3, m.facingIndex(), "south turns to east");
    }

    @Test
    void viewsAreMadeOnceAndMoveToAnAnchorByOffset() {
        Template t = template();
        assertSame(t.view(Rotation.CLOCKWISE_90), t.view(Rotation.CLOCKWISE_90));
        TemplateView v = t.view(Rotation.CLOCKWISE_90);
        assertEquals(Collections.singletonList(Box.between(14, 21, 30, 14, 22, 33)), v.accessRoutesAt(10, 20, 30));
        // The view's marker agrees with the block transform at an anchor for every rotation.
        for (Rotation r : Rotation.values()) {
            Marker m = t.view(r).markers().get(0);
            assertEquals(t.transform(r, 10, 20, 30).worldX(1, 0), 10 + m.x(), r.name());
            assertEquals(t.transform(r, 10, 20, 30).worldY(2), 20 + m.y(), r.name());
            assertEquals(t.transform(r, 10, 20, 30).worldZ(1, 0), 30 + m.z(), r.name());
            assertEquals(t.transform(r, 10, 20, 30).facing(0), m.facingIndex(), r.name());
        }
    }

    @Test
    void compassNames() {
        assertEquals("north", Rotation.NONE.compass());
        assertEquals("east", Rotation.CLOCKWISE_90.compass());
        assertEquals("south", Rotation.CLOCKWISE_180.compass());
        assertEquals("west", Rotation.CLOCKWISE_270.compass());
        for (Rotation r : Rotation.values()) {
            assertSame(r, Rotation.byCompass(r.compass()));
        }
        assertEquals(null, Rotation.byCompass("up"));
        assertSame(Rotation.NONE, Rotation.byCompass("North"));
        assertEquals("90 (east)", Rotation.CLOCKWISE_90.label());
        assertSame(Rotation.CLOCKWISE_180, Rotation.parse("180"));
        assertSame(Rotation.CLOCKWISE_270, Rotation.parse("WEST"));
        assertEquals(null, Rotation.parse("45"));
        assertEquals(null, Rotation.parse("360"));
    }
}
