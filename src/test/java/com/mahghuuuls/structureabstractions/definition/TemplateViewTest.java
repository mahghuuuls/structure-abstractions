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
                VolumeSet.of(Box.between(0, 1, 4, 0, 1, 4)), // preserve, above the floor (a preserve space may not hold template blocks)
                VolumeSet.of(Box.between(8, 0, 4, 8, 1, 4))); // declared terrain change
        return new Template(new ResourceLocation("test:view"), 9, 4, 5, TemplateBlocks.of(blocks), d);
    }

    @Test
    void asBuiltViewKeepsEverything() {
        Template t = template();
        TemplateView v = t.view(Rotation.NONE);
        assertEquals(Box.between(0, 0, 0, 8, 3, 4), v.extent());
        assertEquals(Collections.singletonList(Box.between(0, 1, 0, 3, 2, 0)), v.accessRoutes());
        assertEquals(VolumeSet.of(Box.between(0, 0, 0, 3, 0, 0)), v.accessSupport());
        assertEquals(VolumeSet.of(Box.between(6, 1, 1, 8, 3, 2)), v.clear());
        assertEquals(VolumeSet.of(Box.between(0, 1, 4, 0, 1, 4)), v.preserve());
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
        assertEquals(VolumeSet.of(Box.between(0, 1, 0, 0, 1, 0)), v.preserve());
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
        assertEquals(VolumeSet.of(Box.between(8, 1, 0, 8, 1, 0)), half.preserve());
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
        assertEquals(VolumeSet.of(Box.between(4, 1, 8, 4, 1, 8)), three.preserve());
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

    @Test
    void floorColumnsAreTheColumnsStandingOnTheGroundTurnedLikeEverythingElse() {
        // 3 wide, 2 long, ground layer 1. Lowest blocks: (0,0) at 0, (1,0) at 1, (2,0) at 2 (an
        // overhang), (0,1) at 1, (2,1) at 1; column (1,1) holds only captured air.
        List<TemplateBlock> blocks = new ArrayList<>();
        blocks.add(new TemplateBlock(0, 0, 0, null, null, false));
        blocks.add(new TemplateBlock(0, 1, 0, null, null, false));
        blocks.add(new TemplateBlock(1, 1, 0, null, null, false));
        blocks.add(new TemplateBlock(2, 2, 0, null, null, false));
        blocks.add(new TemplateBlock(0, 1, 1, null, null, false));
        blocks.add(new TemplateBlock(2, 1, 1, null, null, false));
        blocks.add(new TemplateBlock(1, 0, 1, null, null, true));
        Template t = new Template(new ResourceLocation("test:floor"), 3, 3, 2, TemplateBlocks.of(blocks), new Declarations(1, VolumeSet.empty(),
                Collections.<Marker>emptyList(), Collections.<AccessVolume>emptyList(), VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty()));
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("0,0,0", "1,0,1", "0,1,1", "2,1,1")), floor(t.view(Rotation.NONE)));
        // A quarter turn maps (x, z) to (1 - z, x).
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("1,0,0", "1,1,1", "0,0,1", "0,2,1")), floor(t.view(Rotation.CLOCKWISE_90)));
        for (FloorColumn c : t.view(Rotation.CLOCKWISE_180).floorColumns()) {
            assertEquals(c.bottomY(), c.bottom().y(), "the lowest block is kept unturned");
        }
    }

    /** 2 by 2 and 3 high: 12 blocks, 4 columns of the floor, 4 blocks in the highest layer, one with data. */
    @Test
    void theFloorTheHighestLayerAndSavedDataCountAsMemory() {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            blocks.add(new TemplateBlock(i & 1, i >> 2, i >> 1 & 1, null, i == 5 ? new net.minecraft.nbt.NBTTagCompound() : null, false));
        }
        assertEquals(12 + 4 * 20 + 4 * 14 + 9, new Template(new ResourceLocation("test:memory"), 2, 3, 2, TemplateBlocks.of(blocks), Declarations.none()).memory());
    }

    @Test
    void aTemplateCannotBeMadeWithBlocksOrAClearSpaceInsideAPreserveSpace() {
        List<TemplateBlock> blocks = Collections.singletonList(new TemplateBlock(0, 0, 0, null, null, false));
        VolumeSet corner = VolumeSet.of(Box.between(0, 0, 0, 0, 0, 0));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new Template(new ResourceLocation("test:p"), 2, 1, 1,
                TemplateBlocks.of(blocks), new Declarations(0, VolumeSet.empty(), Collections.<Marker>emptyList(), Collections.<AccessVolume>emptyList(),
                        VolumeSet.empty(), corner, VolumeSet.empty())));
        VolumeSet free = VolumeSet.of(Box.between(1, 0, 0, 1, 0, 0));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new Template(new ResourceLocation("test:p"), 2, 1, 1,
                TemplateBlocks.of(blocks), new Declarations(0, VolumeSet.empty(), Collections.<Marker>emptyList(), Collections.<AccessVolume>emptyList(),
                        free, free, VolumeSet.empty())));
    }

    @Test
    void aTemplatesIdentityFollowsItsContent() {
        assertEquals(template().identity(), template().identity(), "the same content gives the same identity");
        List<TemplateBlock> blocks = com.google.common.collect.Lists.newArrayList(template().blocks());
        blocks.add(new TemplateBlock(4, 3, 2, null, null, false));
        Template changed = new Template(new ResourceLocation("test:view"), 9, 4, 5, TemplateBlocks.of(blocks), template().declarations());
        org.junit.jupiter.api.Assertions.assertNotEquals(template().identity(), changed.identity(), "one more block, another identity");
        Template moved = new Template(new ResourceLocation("test:view"), 9, 4, 5, template().blocks(), new Declarations(1, VolumeSet.empty(),
                template().declarations().markers(), template().declarations().access(), template().declarations().clear(),
                template().declarations().preserve(), template().declarations().terrainChange()));
        org.junit.jupiter.api.Assertions.assertNotEquals(template().identity(), moved.identity(), "another ground layer, another identity");

        // Block data: the same entries give the same identity whatever order they were put in.
        // "Aa" and "BB" share a hash code, so a hash map keeps them in the order they were put in.
        net.minecraft.nbt.NBTTagCompound ab = new net.minecraft.nbt.NBTTagCompound();
        ab.setString("Aa", "x");
        ab.setInteger("BB", 4);
        net.minecraft.nbt.NBTTagCompound ba = new net.minecraft.nbt.NBTTagCompound();
        ba.setInteger("BB", 4);
        ba.setString("Aa", "x");
        // The two compounds give their keys in different orders, whatever the logging settings.
        org.junit.jupiter.api.Assertions.assertNotEquals(new java.util.ArrayList<>(ab.getKeySet()), new java.util.ArrayList<>(ba.getKeySet()),
                "the keys come out in the order they were put in");
        net.minecraft.nbt.NBTTagCompound other = ab.copy();
        other.setInteger("BB", 5);
        assertEquals(withData(ab).identity(), withData(ba).identity());
        org.junit.jupiter.api.Assertions.assertNotEquals(withData(ab).identity(), withData(other).identity(), "other block data, another identity");
    }

    private static Template withData(net.minecraft.nbt.NBTTagCompound data) {
        List<TemplateBlock> blocks = com.google.common.collect.Lists.newArrayList(template().blocks());
        blocks.add(new TemplateBlock(4, 3, 2, null, data, false));
        return new Template(new ResourceLocation("test:view"), 9, 4, 5, TemplateBlocks.of(blocks), template().declarations());
    }

    private static java.util.Set<String> floor(TemplateView v) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (FloorColumn c : v.floorColumns()) {
            out.add(c.x() + "," + c.z() + "," + c.bottomY());
        }
        return out;
    }
}
