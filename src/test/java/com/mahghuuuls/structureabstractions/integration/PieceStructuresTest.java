package com.mahghuuuls.structureabstractions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Random;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureComponent;
import net.minecraft.world.gen.structure.StructureStart;
import net.minecraft.world.gen.structure.template.TemplateManager;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

class PieceStructuresTest {

    private static final class Piece extends StructureComponent {
        Piece(int x0, int y0, int z0, int x1, int y1, int z1) {
            boundingBox = new StructureBoundingBox(x0, y0, z0, x1, y1, z1);
        }

        @Override
        protected void writeStructureToNBT(NBTTagCompound tag) {
        }

        @Override
        protected void readStructureFromNBT(NBTTagCompound tag, TemplateManager manager) {
        }

        @Override
        public boolean addComponentParts(World world, Random random, StructureBoundingBox clip) {
            return true;
        }
    }

    private static final class Start extends StructureStart {
        Start(int chunkX, int chunkZ, Piece... pieces) {
            super(chunkX, chunkZ);
            for (Piece p : pieces) {
                components.add(p);
            }
        }
    }

    @Test
    void theBoxHoldsEveryPieceAlsoWhenTheStartNeverWorkedOutItsOwn() {
        AdapterHook.Request r = PieceStructures.request("Tower", new Start(-7, 31, new Piece(-100, 40, 500, -80, 60, 520), new Piece(-79, 20, 490, -60, 90, 499)));
        assertEquals(Box.between(-108, 18, 482, -52, 255, 528), r.envelope);
        assertEquals("Tower@-7,31 " + r.envelope, r.key);
        assertNotEquals(r.key, PieceStructures.request("Tower", new Start(-7, 31, new Piece(-100, 40, 500, -80, 60, 521), new Piece(-79, 20, 490, -60, 90, 499))).key,
                "another layout in the same chunk is another structure");
        assertEquals(0, r.entrances.size());
    }

    @Test
    void thePiecesKeepTheirOwnBoxes() {
        Piece first = new Piece(0, 40, 0, 10, 50, 10);
        PieceStructures.request("Tower", new Start(0, 0, first, new Piece(50, 40, 50, 60, 50, 60)));
        assertEquals(10, first.getBoundingBox().maxX);
    }

    @Test
    void theBoxStaysInTheWorld() {
        assertEquals(Box.between(-8, 0, -8, 9, 255, 9), PieceStructures.around(new StructureBoundingBox(0, 1, 0, 1, 254, 1)));
    }

    @Test
    void nothingIsAskedForAStructureWithoutAPiece() {
        assertNull(PieceStructures.request("Tower", new Start(0, 0)));
    }
}
