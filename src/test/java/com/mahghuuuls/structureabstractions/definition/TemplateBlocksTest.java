package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;

/** The blocks of a template come back as they were given, in their order, for any part of it. */
class TemplateBlocksTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Blocks in a shuffled order over 40 by 6 by 35, some positions twice, some air, some with data. */
    private static List<TemplateBlock> mixed(long seed) {
        Random random = new Random(seed);
        IBlockState[] states = {Blocks.STONE.getDefaultState(), Blocks.AIR.getDefaultState(), Blocks.CHEST.getDefaultState()};
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            int kind = random.nextInt(3);
            NBTTagCompound data = null;
            if (kind == 2) {
                data = new NBTTagCompound();
                data.setInteger("n", i);
            }
            blocks.add(new TemplateBlock(random.nextInt(40), random.nextInt(6), random.nextInt(35), states[kind], data, kind == 1));
        }
        return blocks;
    }

    static String text(TemplateBlock b) {
        return b.x() + "," + b.y() + "," + b.z() + " " + b.state() + " " + b.air() + " " + b.tileData();
    }

    private static List<String> texts(Iterable<TemplateBlock> blocks) {
        List<String> out = new ArrayList<>();
        for (TemplateBlock b : blocks) {
            out.add(text(b));
        }
        return out;
    }

    @Test
    void theBlocksComeBackInTheirOrder() {
        List<TemplateBlock> given = mixed(1);
        TemplateBlocks blocks = TemplateBlocks.of(given);
        assertEquals(given.size(), blocks.size());
        assertEquals(texts(given), texts(blocks));
        assertEquals(texts(given.subList(700, 1900)), texts(blocks.between(700, 1900)));
        assertEquals(Collections.emptyList(), texts(blocks.between(5, 5)));
        assertThrows(IndexOutOfBoundsException.class, () -> blocks.between(0, 3001));
    }

    @Test
    void thePartOfSomeColumnsKeepsTheOrderOfTheWholeAndMissesNothing() {
        List<TemplateBlock> given = mixed(2);
        TemplateBlocks blocks = TemplateBlocks.of(given);
        Random random = new Random(3);
        int several = 0;
        for (int i = 0; i < 300; i++) {
            Box box = Box.ofSize(random.nextInt(60) - 10, random.nextInt(9) - 3, random.nextInt(60) - 10, 1 + random.nextInt(34), 1, 1 + random.nextInt(34));
            List<String> expected = new ArrayList<>();
            for (TemplateBlock b : given) {
                if (b.x() >= box.minX() && b.x() <= box.maxX() && b.z() >= box.minZ() && b.z() <= box.maxZ()) {
                    expected.add(text(b));
                }
            }
            assertEquals(expected, texts(blocks.in(box)), box.toString());
            several += expected.size() > 256 ? 1 : 0;
        }
        assertTrue(several > 50, "many boxes meet several areas of the index");
    }

    @Test
    void theFarthestPlacesAreKept() {
        TemplateBlock far = new TemplateBlock(4095, 255, 4095, Blocks.STONE.getDefaultState(), null, false);
        TemplateBlocks blocks = TemplateBlocks.of(Collections.singletonList(far));
        assertEquals(Box.between(4095, 255, 4095, 4095, 255, 4095), blocks.solidBounds());
        assertEquals(Collections.singletonList(text(far)), texts(blocks.in(Box.between(4090, 0, 4090, 5000, 0, 5000))));
        for (int[] at : new int[][] {{4096, 0, 0}, {0, 256, 0}, {0, 0, 4096}, {-1, 0, 0}, {0, -1, 0}, {0, 0, -1}}) {
            assertThrows(IllegalArgumentException.class, () -> TemplateBlocks.of(Collections.singletonList(
                    new TemplateBlock(at[0], at[1], at[2], Blocks.STONE.getDefaultState(), null, false))));
        }
    }

    @Test
    void onlyBlocksOtherThanAirCountForTheBounds() {
        TemplateBlock air = new TemplateBlock(9, 3, 9, Blocks.AIR.getDefaultState(), null, true);
        TemplateBlock stone = new TemplateBlock(2, 1, 4, Blocks.STONE.getDefaultState(), null, false);
        TemplateBlock other = new TemplateBlock(1, 2, 5, Blocks.STONE.getDefaultState(), null, false);
        assertEquals(Box.between(1, 1, 4, 2, 2, 5), TemplateBlocks.of(java.util.Arrays.asList(air, stone, other)).solidBounds());
        assertNull(TemplateBlocks.of(Collections.singletonList(air)).solidBounds());
        assertEquals(0, TemplateBlocks.of(Collections.<TemplateBlock>emptyList()).size());
    }

    @Test
    void theColumnsOfAWorldBoxAreFoundInEveryRotation() {
        for (Rotation rotation : Rotation.values()) {
            TemplateTransform t = TemplateTransform.of(40, 6, 35, rotation, -50, 60, 7);
            Box part = Box.between(3, 1, 5, 20, 4, 30);
            assertEquals(part, t.toTemplate(t.toWorld(part)), rotation.toString());
        }
    }
}
