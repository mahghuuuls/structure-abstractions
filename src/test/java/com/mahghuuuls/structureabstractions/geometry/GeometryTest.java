package com.mahghuuuls.structureabstractions.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GeometryTest {

    // Boxes.

    @Test
    void cornersAreInclusive() {
        Box single = Box.between(5, 64, 5, 5, 64, 5);
        assertEquals(1, single.sizeX());
        assertEquals(1, single.sizeY());
        assertEquals(1, single.sizeZ());
        assertTrue(single.contains(5, 64, 5));
        assertFalse(single.contains(6, 64, 5));
        assertEquals(Box.ofSize(0, 0, 0, 9, 4, 12), Box.between(8, 3, 11, 0, 0, 0));
    }

    @Test
    void touchingBoxesDoNotIntersectAndHaveNoGap() {
        Box a = Box.ofSize(0, 0, 0, 4, 4, 4);
        Box b = Box.ofSize(4, 0, 0, 4, 4, 4);
        assertFalse(a.intersects(b));
        assertEquals(0, a.horizontalGap(b));
    }

    @Test
    void sharedBlockMeansIntersection() {
        Box a = Box.ofSize(0, 0, 0, 4, 4, 4);
        Box b = Box.ofSize(3, 3, 3, 4, 4, 4);
        assertTrue(a.intersects(b));
        assertTrue(b.intersects(a));
        assertEquals(0, a.horizontalGap(b));
    }

    @Test
    void stackedBoxesDoNotIntersectButShareColumns() {
        Box shrine = Box.ofSize(0, 64, 0, 5, 6, 5);
        Box dungeon = Box.ofSize(0, 20, 0, 9, 10, 9);
        assertFalse(shrine.intersects(dungeon));
        assertEquals(0, shrine.horizontalGap(dungeon));
    }

    @Test
    void gapCountsEmptyColumnsAtAnyHeight() {
        Box a = Box.ofSize(0, 64, 0, 9, 5, 9);
        Box b = Box.ofSize(9 + 32, 10, 0, 9, 5, 9);
        assertEquals(32, a.horizontalGap(b));
        assertEquals(32, b.horizontalGap(a));
        assertEquals(31, a.horizontalGap(b.offset(-1, 0, 0)));
    }

    @Test
    void diagonalGapUsesTheLargerAxis() {
        Box a = Box.ofSize(0, 0, 0, 1, 1, 1);
        Box b = Box.ofSize(11, 0, 21, 1, 1, 1);
        assertEquals(20, a.horizontalGap(b));
    }

    @Test
    void boxContainment() {
        Box template = Box.ofSize(0, 0, 0, 9, 6, 12);
        assertTrue(template.contains(Box.between(0, 0, 0, 8, 5, 11)));
        assertTrue(template.contains(Box.between(3, 1, 3, 3, 1, 3)));
        assertFalse(template.contains(Box.between(0, 0, 0, 9, 5, 11)));
        assertFalse(template.contains(Box.between(0, -1, 0, 8, 5, 11)));
        assertFalse(template.contains(Box.between(0, 0, 0, 8, 5, 12)));
        assertFalse(template.contains(Box.between(-1, 0, 0, 8, 5, 11)));
        assertFalse(template.contains(Box.between(0, 0, -1, 8, 5, 11)));
        assertFalse(template.contains(Box.between(0, 0, 0, 8, 6, 11)));
    }

    @Test
    void populationAreaFitCountsWidthAndLength() {
        assertTrue(Box.ofSize(0, 0, 0, 16, 200, 16).fitsInPopulationArea());
        assertFalse(Box.ofSize(0, 0, 0, 17, 1, 9).fitsInPopulationArea());
        assertFalse(Box.ofSize(0, 0, 0, 9, 1, 17).fitsInPopulationArea());
    }

    @Test
    void invalidSizesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Box.ofSize(0, 0, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> Box.ofSize(0, 0, 0, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> Box.ofSize(0, 0, 0, 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(0, 9, 9, Rotation.NONE));
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(9, 0, 9, Rotation.NONE));
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(9, 9, 0, Rotation.NONE));
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(9, 9, 9, null));
    }

    // Rotations.

    @Test
    void clockwiseTurnMovesEastToSouth() {
        // In a 9 wide, 12 long template, the block at the east end of the north row ends up at the
        // south end of the east column after one clockwise turn.
        assertEquals(11, Rotation.CLOCKWISE_90.rotateX(8, 0, 9, 12));
        assertEquals(8, Rotation.CLOCKWISE_90.rotateZ(8, 0, 9, 12));
        assertEquals(0, Rotation.CLOCKWISE_180.rotateX(8, 0, 9, 12));
        assertEquals(11, Rotation.CLOCKWISE_180.rotateZ(8, 0, 9, 12));
        assertEquals(0, Rotation.CLOCKWISE_270.rotateX(8, 0, 9, 12));
        assertEquals(0, Rotation.CLOCKWISE_270.rotateZ(8, 0, 9, 12));
    }

    @Test
    void repeatedQuarterTurnsEqualTheLargerRotations() {
        Box room = Box.between(1, 0, 2, 3, 5, 7);
        int sizeX = 9;
        int sizeZ = 12;
        Box turned = room;
        int x = sizeX;
        int z = sizeZ;
        for (int k = 1; k <= 4; k++) {
            turned = Rotation.CLOCKWISE_90.rotate(turned, x, z);
            int nextX = Rotation.CLOCKWISE_90.rotatedSizeX(x, z);
            z = Rotation.CLOCKWISE_90.rotatedSizeZ(x, z);
            x = nextX;
            assertEquals(Rotation.byQuarterTurns(k).rotate(room, sizeX, sizeZ), turned, "after " + k + " quarter turns");
        }
        assertEquals(room, turned);
        assertEquals(sizeX, x);
        assertEquals(sizeZ, z);
    }

    @Test
    void rotatedFootprintStaysInsideRotatedBounds() {
        int sizeX = 9;
        int sizeZ = 12;
        Box whole = Box.ofSize(0, 0, 0, sizeX, 1, sizeZ);
        for (Rotation r : Rotation.values()) {
            Box turned = r.rotate(whole, sizeX, sizeZ);
            assertEquals(Box.ofSize(0, 0, 0, r.rotatedSizeX(sizeX, sizeZ), 1, r.rotatedSizeZ(sizeX, sizeZ)), turned, r.name());
        }
        assertEquals(12, Rotation.CLOCKWISE_90.rotatedSizeX(sizeX, sizeZ));
        assertEquals(9, Rotation.CLOCKWISE_90.rotatedSizeZ(sizeX, sizeZ));
    }

    @Test
    void directionIndexesTurnClockwise() {
        int south = 0;
        int west = 1;
        int north = 2;
        int east = 3;
        assertEquals(west, Rotation.CLOCKWISE_90.rotateHorizontalIndex(south));
        assertEquals(south, Rotation.CLOCKWISE_90.rotateHorizontalIndex(east));
        assertEquals(south, Rotation.CLOCKWISE_180.rotateHorizontalIndex(north));
        assertEquals(south, Rotation.CLOCKWISE_270.rotateHorizontalIndex(west));
        assertEquals(east, Rotation.NONE.rotateHorizontalIndex(east));
        assertEquals(Rotation.CLOCKWISE_90, Rotation.byQuarterTurns(-3));
    }

    @Test
    void directionIndexesFollowPositionRotation() {
        // A neighbour one block away in each direction must end up in the rotated direction.
        int[][] offsets = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}}; // south, west, north, east as (dx, dz)
        int sizeX = 5;
        int sizeZ = 7;
        for (Rotation r : Rotation.values()) {
            TemplateTransform t = TemplateTransform.atOrigin(sizeX, 1, sizeZ, r);
            for (int index = 0; index < 4; index++) {
                int x = 2 + offsets[index][0];
                int z = 3 + offsets[index][1];
                int dx = t.worldX(x, z) - t.worldX(2, 3);
                int dz = t.worldZ(x, z) - t.worldZ(2, 3);
                int expected = t.facing(index);
                assertEquals(offsets[expected][0], dx, r + " index " + index);
                assertEquals(offsets[expected][1], dz, r + " index " + index);
            }
        }
    }

    // Template transforms.

    @Test
    void anchorIsTheRotatedFootprintMinimumCorner() {
        TemplateTransform t = TemplateTransform.of(9, 6, 12, Rotation.CLOCKWISE_90, 100, 64, 200);
        assertEquals(Box.ofSize(100, 64, 200, 12, 6, 9), t.footprint());
        assertTrue(t.footprint().contains(t.toWorld(Box.ofSize(0, 0, 0, 9, 6, 12))));
        assertEquals(t.footprint(), t.toWorld(Box.ofSize(0, 0, 0, 9, 6, 12)));
        assertEquals(64 + 3, t.worldY(3));
    }

    @Test
    void transformAgreesWithVanillaTemplatePlacement() {
        // Vanilla 1.12.2 Template: transformedBlockPos turns (x, z) to (x, z) for NONE, (-z, x) for
        // CLOCKWISE_90, (-x, -z) for CLOCKWISE_180 and (z, -x) for COUNTERCLOCKWISE_90, relative to the
        // start position; getZeroPositionWithTransform moves the start by (0, 0), (sizeZ-1, 0),
        // (sizeX-1, sizeZ-1) and (0, sizeX-1). Started there, vanilla must match these positions.
        int sizeX = 9;
        int sizeZ = 12;
        int ax = -40;
        int az = 75;
        for (Rotation r : Rotation.values()) {
            TemplateTransform t = TemplateTransform.of(sizeX, 4, sizeZ, r, ax, 60, az);
            int[] start = vanillaStart(r, ax, az, sizeX, sizeZ);
            for (int x = 0; x < sizeX; x++) {
                for (int z = 0; z < sizeZ; z++) {
                    int[] v = vanillaTurn(r, x, z);
                    assertEquals(start[0] + v[0], t.worldX(x, z), r + " x at " + x + "," + z);
                    assertEquals(start[1] + v[1], t.worldZ(x, z), r + " z at " + x + "," + z);
                }
            }
        }
    }

    private static int[] vanillaTurn(Rotation r, int x, int z) {
        switch (r) {
            case CLOCKWISE_90:
                return new int[] {-z, x};
            case CLOCKWISE_180:
                return new int[] {-x, -z};
            case CLOCKWISE_270:
                return new int[] {z, -x};
            default:
                return new int[] {x, z};
        }
    }

    private static int[] vanillaStart(Rotation r, int ax, int az, int sizeX, int sizeZ) {
        switch (r) {
            case CLOCKWISE_90:
                return new int[] {ax + sizeZ - 1, az};
            case CLOCKWISE_180:
                return new int[] {ax + sizeX - 1, az + sizeZ - 1};
            case CLOCKWISE_270:
                return new int[] {ax, az + sizeX - 1};
            default:
                return new int[] {ax, az};
        }
    }

    @Test
    void transformMovesEveryBoxOfAVolumeSet() {
        VolumeSet stairs = VolumeSet.of(Box.between(0, 0, 0, 0, 0, 0), Box.between(8, 0, 11, 8, 0, 11));
        VolumeSet world = TemplateTransform.of(9, 1, 12, Rotation.CLOCKWISE_90, 10, 70, 20).toWorld(stairs);
        assertEquals(VolumeSet.of(Box.between(21, 70, 20, 21, 70, 20), Box.between(10, 70, 28, 10, 70, 28)), world);
    }

    @Test
    void facingIndexMustBeHorizontal() {
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(3, 3, 3, Rotation.NONE).facing(4));
        assertThrows(IllegalArgumentException.class, () -> TemplateTransform.atOrigin(3, 3, 3, Rotation.NONE).facing(-1));
    }

    // Volume sets.

    @Test
    void volumeSetsIntersectAndMeasureByTheirClosestBoxes() {
        VolumeSet ruin = VolumeSet.of(Box.ofSize(0, 64, 0, 9, 5, 9), Box.ofSize(3, 60, 9, 3, 5, 4));
        VolumeSet other = VolumeSet.of(Box.ofSize(40, 64, 0, 5, 5, 5), Box.ofSize(3, 60, 13 + 20, 3, 3, 3));
        assertEquals(20, ruin.horizontalGap(other));
        assertFalse(ruin.intersects(other));
        assertTrue(ruin.intersects(VolumeSet.of(Box.between(4, 61, 11, 4, 61, 11))));
        assertEquals(Box.between(0, 60, 0, 8, 68, 12), ruin.bounds());
    }

    @Test
    void unionKeepsEveryBox() {
        VolumeSet a = VolumeSet.of(Box.ofSize(0, 0, 0, 2, 2, 2));
        VolumeSet b = VolumeSet.of(Box.ofSize(10, 0, 0, 2, 2, 2));
        VolumeSet both = a.union(b);
        assertEquals(2, both.boxes().size());
        assertTrue(both.intersects(Box.between(11, 1, 1, 11, 1, 1)));
        assertTrue(both.intersects(Box.between(0, 0, 0, 0, 0, 0)));
        assertEquals(a, a.union(VolumeSet.empty()));
        assertEquals(b, VolumeSet.empty().union(b));
    }

    @Test
    void emptyAndNullAreHandled() {
        assertThrows(IllegalStateException.class, () -> VolumeSet.empty().bounds());
        assertThrows(IllegalStateException.class, () -> VolumeSet.empty().horizontalGap(VolumeSet.of(Box.ofSize(0, 0, 0, 1, 1, 1))));
        assertFalse(VolumeSet.empty().intersects(Box.ofSize(0, 0, 0, 1, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> VolumeSet.of(Box.ofSize(0, 0, 0, 1, 1, 1), null));
    }

    @Test
    void volumeSetOffsetMovesEveryBoxOnEveryAxis() {
        VolumeSet set = VolumeSet.of(Box.between(0, 0, 0, 1, 2, 3), Box.between(5, 6, 7, 5, 6, 7));
        assertEquals(VolumeSet.of(Box.between(10, -20, 30, 11, -18, 33), Box.between(15, -14, 37, 15, -14, 37)), set.offset(10, -20, 30));
        assertEquals(set, set.offset(0, 0, 0));
        assertEquals(VolumeSet.empty(), VolumeSet.empty().offset(1, 2, 3));
    }

    @Test
    void sharedColumnsIgnoreHeightButNotTouching() {
        Box a = Box.between(0, 0, 0, 4, 2, 4);
        assertTrue(a.sharesColumnsWith(Box.between(4, 100, 4, 6, 101, 6)), "one common column, far above");
        assertFalse(a.sharesColumnsWith(Box.between(5, 0, 0, 6, 2, 4)), "touching side by side");
        assertTrue(VolumeSet.of(Box.between(20, 0, 20, 21, 0, 21), a).sharesColumnsWith(VolumeSet.of(Box.between(2, -50, 2, 2, -50, 2))));
        assertFalse(VolumeSet.of(a).sharesColumnsWith(VolumeSet.empty()));
    }

    @Test
    void volumeSetsAnswerAsTheirBoxesDo() {
        java.util.Random random = new java.util.Random(48);
        int[] met = new int[4];
        for (int round = 0; round < 4000; round++) {
            java.util.List<Box> a = boxes(random);
            java.util.List<Box> b = boxes(random);
            VolumeSet setA = VolumeSet.of(a);
            VolumeSet setB = VolumeSet.of(b);
            Box near = a.isEmpty() ? Box.ofSize(0, 0, 0, 1, 1, 1) : a.get(0);
            int x = near.minX() + random.nextInt(8) - 2;
            int y = near.minY() + random.nextInt(8) - 2;
            int z = near.minZ() + random.nextInt(8) - 2;
            boolean holds = a.stream().anyMatch(box -> box.contains(x, y, z));
            boolean meetsBox = !b.isEmpty() && a.stream().anyMatch(box -> box.intersects(b.get(0)));
            boolean meets = a.stream().anyMatch(box -> b.stream().anyMatch(box::intersects));
            boolean columns = a.stream().anyMatch(box -> b.stream().anyMatch(box::sharesColumnsWith));
            assertEquals(holds, setA.contains(x, y, z));
            assertEquals(meetsBox, !b.isEmpty() && setA.intersects(b.get(0)));
            assertEquals(meets, setA.intersects(setB));
            assertEquals(columns, setA.sharesColumnsWith(setB));
            if (!a.isEmpty() && !b.isEmpty()) {
                int gap = a.stream().mapToInt(box -> b.stream().mapToInt(box::horizontalGap).min().getAsInt()).min().getAsInt();
                assertEquals(gap, setA.horizontalGap(setB));
                met[3] += gap > 0 ? 1 : 0;
            }
            met[0] += holds ? 1 : 0;
            met[1] += meets ? 1 : 0;
            met[2] += columns && !meets ? 1 : 0;
        }
        for (int m : met) {
            assertTrue(m > 100, "each answer came often: " + java.util.Arrays.toString(met));
        }
    }

    private static java.util.List<Box> boxes(java.util.Random random) {
        java.util.List<Box> out = new java.util.ArrayList<>();
        for (int n = random.nextInt(4); n > 0; n--) {
            out.add(Box.ofSize(random.nextInt(16), random.nextInt(8), random.nextInt(16), 1 + random.nextInt(8), 1 + random.nextInt(8), 1 + random.nextInt(8)));
        }
        return out;
    }
}
