package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;

class VanillaStructureIndexTest {

    private static final int TOP = 255;
    /**
     * Stands in for the game's record object, which keys the parsed starts by identity. The tag
     * itself would not do: its hash code follows its content.
     */
    private static final Object OWNER = new Object();

    private static NBTTagIntArray bb(Box b) {
        return new NBTTagIntArray(new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()});
    }

    private static NBTTagCompound piece(String id, Box b) {
        NBTTagCompound t = new NBTTagCompound();
        t.setString("id", id);
        t.setTag("BB", bb(b));
        return t;
    }

    /** A saved start as the game writes it: id, box of all its pieces, and the pieces. */
    private static NBTTagCompound start(String id, NBTTagCompound... pieces) {
        NBTTagCompound t = new NBTTagCompound();
        t.setString("id", id);
        NBTTagList children = new NBTTagList();
        Box all = null;
        for (NBTTagCompound p : pieces) {
            children.appendTag(p);
            int[] c = p.getIntArray("BB");
            Box b = Box.between(c[0], c[1], c[2], c[3], c[4], c[5]);
            all = all == null ? b : all.union(b);
        }
        t.setTag("BB", bb(all));
        t.setTag("Children", children);
        return t;
    }

    @Test
    void eachStructureCountsWhereItsPiecesCanWrite() {
        Box saved = Box.between(10, 64, 10, 15, 70, 15);
        Box everyHeight = Box.between(10, 0, 10, 15, TOP, 15);
        Box downToTheBottom = Box.between(10, 0, 10, 15, 70, 15);
        assertEquals(everyHeight, VanillaStructureIndex.counted("Village", "x", saved, TOP));
        assertEquals(everyHeight, VanillaStructureIndex.counted("Temple", "x", saved, TOP), "desert and jungle temples, igloos, witch huts");
        assertEquals(downToTheBottom, VanillaStructureIndex.counted("Monument", "x", saved, TOP));
        assertEquals(downToTheBottom, VanillaStructureIndex.counted("Fortress", "x", saved, TOP));
        assertEquals(downToTheBottom, VanillaStructureIndex.counted("Mansion", "x", saved, TOP));
        assertEquals(Box.between(10, 63, 10, 15, 70, 15), VanillaStructureIndex.counted("Mineshaft", "MSCorridor", saved, TOP),
                "corridors lay planks one block below their box");
        // An igloo is built from its saved corner with a turn the game does not save: 7 columns every way, every height.
        assertEquals(Box.between(3, 0, 3, 17, TOP, 17), VanillaStructureIndex.counted("Temple", "Iglu", saved, TOP));
        assertEquals(everyHeight, VanillaStructureIndex.counted("Temple", "TeSH", saved, TOP), "a witch hut");
        assertEquals(saved, VanillaStructureIndex.counted("Stronghold", "x", saved, TOP));
        assertEquals(everyHeight, VanillaStructureIndex.counted("SilverDungeon", "x", saved, TOP), "a structure of another mod");
        assertEquals(everyHeight, VanillaStructureIndex.above("SilverDungeon", everyHeight, TOP));
        assertEquals(saved, VanillaStructureIndex.below("SilverDungeon", "x", saved, -1, everyHeight, VanillaStructureIndex.Levels.DEFAULT));
        assertEquals(downToTheBottom, VanillaStructureIndex.above("Fortress", downToTheBottom, TOP));
        assertEquals(saved, VanillaStructureIndex.counted("EndCity", "x", saved, TOP));
        assertEquals(Box.between(saved.minX(), 0, saved.minZ(), saved.maxX(), TOP, saved.maxZ()), VanillaStructureIndex.above("EndCity", saved, TOP),
                "no sky structure shares a column with an End city");
    }

    @Test
    void forTheSkyBuildingsCountAtEveryHeightAndDeepPiecesNowhere() {
        Box saved = Box.between(10, 40, 10, 15, 60, 15);
        VanillaStructureIndex index = new VanillaStructureIndex();
        Box high = Box.between(0, 150, 0, 30, 160, 30);
        for (String name : VanillaStructureIndex.NAMES) {
            NBTTagCompound features = new NBTTagCompound();
            features.setTag("[0,0]", start(name, piece("x", saved)));
            boolean building = name.equals("Village") || name.equals("Temple") || name.equals("Monument") || name.equals("Mansion")
                    || name.equals("EndCity");
            List<VanillaStructureIndex.Piece> found = index.near(name, name, features, high, p -> p.above, TOP, VanillaStructureIndex.Levels.DEFAULT);
            assertEquals(building ? 1 : 0, found.size(), name + " under y 150");
            if (building) {
                assertEquals(Box.between(10, 0, 10, 15, TOP, 15), found.get(0).above, name);
            }
            // At the height of the piece itself a mineshaft and a stronghold do not count either.
            boolean never = name.equals("Mineshaft") || name.equals("Stronghold");
            assertEquals(never ? 0 : 1, index.near(name, name, features, Box.between(0, 50, 0, 30, 55, 30), p -> p.above, TOP,
                    VanillaStructureIndex.Levels.DEFAULT).size(), name + " at its height");
        }
        // The columns an igloo can reach with any turn.
        assertEquals(Box.between(3, 0, 3, 17, TOP, 17), VanillaStructureIndex.above("Temple", VanillaStructureIndex.counted("Temple", "Iglu", saved, TOP), TOP));
    }

    @Test
    void piecesAreFoundByTheirCountedBox() {
        VanillaStructureIndex index = new VanillaStructureIndex();
        NBTTagCompound villages = new NBTTagCompound();
        villages.setTag("[0,0]", start("Village", piece("ViSH", Box.between(10, 64, 10, 15, 70, 15)), piece("ViSR", Box.between(16, 64, 10, 40, 66, 12))));
        // High above the saved box, the village piece still counts.
        List<VanillaStructureIndex.Piece> high = index.near(OWNER, "Village", villages, Box.between(0, 200, 0, 12, 210, 12), TOP);
        assertEquals(1, high.size());
        assertEquals("ViSH", high.get(0).id);
        assertEquals(Box.between(10, 64, 10, 15, 70, 15), high.get(0).saved);
        assertEquals(Box.between(10, 0, 10, 15, TOP, 15), high.get(0).counted);
        assertTrue(high.get(0).toString().startsWith("Village piece ViSH saved "));

        NBTTagCompound mineshafts = new NBTTagCompound();
        mineshafts.setTag("[3,3]", start("Mineshaft", piece("MSCorridor", Box.between(40, 10, 40, 60, 20, 44))));
        assertEquals(0, index.near(OWNER, "Mineshaft", mineshafts, Box.between(40, 60, 40, 60, 70, 44), TOP).size(),
                "a deep mineshaft piece is not near a spot at the surface above it");
        assertEquals(1, index.near(OWNER, "Mineshaft", mineshafts, Box.between(40, 15, 40, 60, 70, 44), TOP).size());
        assertEquals(0, index.near(OWNER, "Mineshaft", mineshafts, Box.between(100, 0, 100, 120, TOP, 120), TOP).size(),
                "a start far away gives nothing");
    }

    @Test
    void startsWithoutABoxAreSkipped() {
        VanillaStructureIndex index = new VanillaStructureIndex();
        NBTTagCompound features = new NBTTagCompound();
        NBTTagCompound noBox = new NBTTagCompound();
        noBox.setString("id", "Temple");
        features.setTag("[1,1]", noBox);
        features.setTag("[2,2]", start("Temple", piece("TeDP", Box.between(32, 64, 32, 52, 78, 52))));
        List<VanillaStructureIndex.Piece> found = index.near(OWNER, "Temple", features, Box.between(0, 0, 0, 100, TOP, 100), TOP);
        assertEquals(1, found.size());
        assertEquals("TeDP", found.get(0).id);
    }

    @Test
    void aStartTheGameSavesAgainIsReadAgain() {
        VanillaStructureIndex index = new VanillaStructureIndex();
        NBTTagCompound features = new NBTTagCompound();
        features.setTag("[0,0]", start("Mansion", piece("Mansion", Box.between(0, 70, 0, 10, 80, 10))));
        Box area = Box.between(0, 0, 0, 40, TOP, 40);
        assertEquals(Box.between(0, 0, 0, 10, 80, 10), index.near(OWNER, "Mansion", features, area, TOP).get(0).counted);
        features.setTag("[0,0]", start("Mansion", piece("Mansion", Box.between(20, 70, 20, 30, 90, 30))));
        assertEquals(Box.between(20, 0, 20, 30, 90, 30), index.near(OWNER, "Mansion", features, area, TOP).get(0).counted);
    }
    @Test
    void underVillagesAndTemplesUndergroundCandidatesCountDownToAGap() {
        VanillaStructureIndex.Levels levels = VanillaStructureIndex.Levels.DEFAULT;
        Box house = Box.between(10, 60, 10, 15, 70, 15);
        Box counted = VanillaStructureIndex.counted("Village", "ViBH", house, TOP);
        assertEquals(Box.between(10, 52, 10, 15, TOP, 15), VanillaStructureIndex.below("Village", "ViBH", house, 61, counted, levels),
                "a built piece counts from its saved bottom, 8 blocks of gap below");
        assertEquals(Box.between(10, 64 - 1 - 10 - 8, 10, 15, TOP, 15), VanillaStructureIndex.below("Village", "ViBH", house, -1, counted, levels),
                "one not built yet counts from its whole height below the lowest average ground it can be moved to");
        Box path = Box.between(10, 64, 10, 12, 64, 40);
        assertEquals(Box.between(10, 63 - 2 - 8, 10, 12, TOP, 40),
                VanillaStructureIndex.below("Village", "ViSR", path, -1, VanillaStructureIndex.counted("Village", "ViSR", path, TOP), levels),
                "a path writes only from the sea level to 2 below it");
        Box pyramid = Box.between(32, 64, 32, 52, 78, 52);
        assertEquals(Box.between(32, 64 - 14 - 8, 32, 52, TOP, 52), VanillaStructureIndex.below("Temple", "TeDP", pyramid, -1,
                VanillaStructureIndex.counted("Temple", "TeDP", pyramid, TOP), levels), "a desert temple's chamber, 14 below its box");
        Box jungle = Box.between(0, 70, 0, 11, 79, 14);
        assertEquals(Box.between(0, 70 - 4 - 8, 0, 11, TOP, 14), VanillaStructureIndex.below("Temple", "TeJP", jungle, 70,
                VanillaStructureIndex.counted("Temple", "TeJP", jungle, TOP), levels));
        Box igloo = Box.between(10, 64, 10, 16, 68, 17);
        Box iglooCounted = VanillaStructureIndex.counted("Temple", "Iglu", igloo, TOP);
        assertEquals(Box.between(3, 63 - 39 - 8, 3, 17, TOP, 17), VanillaStructureIndex.below("Temple", "Iglu", igloo, -1, iglooCounted, levels),
                "an igloo's basement over the columns its turn can reach");
        Box other = Box.between(0, 60, 0, 5, 66, 5);
        Box otherCounted = VanillaStructureIndex.counted("Village", "ModHouse", other, TOP);
        assertEquals(otherCounted, VanillaStructureIndex.below("Village", "ModHouse", other, 61, otherCounted, levels),
                "a piece the game does not have counts at every height");
        Box corridor = Box.between(0, 20, 0, 30, 22, 2);
        Box corridorCounted = VanillaStructureIndex.counted("Mineshaft", "MSCorridor", corridor, TOP);
        assertEquals(corridorCounted, VanillaStructureIndex.below("Mineshaft", "MSCorridor", corridor, -1, corridorCounted, levels));
    }

    @Test
    void theSavedHeightOfAPieceTheGameMovedIsRead() {
        VanillaStructureIndex index = new VanillaStructureIndex();
        NBTTagCompound features = new NBTTagCompound();
        NBTTagCompound built = piece("ViBH", Box.between(10, 70, 10, 15, 78, 15));
        built.setInteger("HPos", 71);
        NBTTagCompound waiting = piece("ViBH", Box.between(30, 64, 30, 35, 72, 35));
        waiting.setInteger("HPos", -1);
        features.setTag("[0,0]", start("Village", built, waiting));
        List<VanillaStructureIndex.Piece> found = index.near(OWNER, "Village", features, Box.between(0, 0, 0, 40, TOP, 40), p -> p.counted, TOP,
                new VanillaStructureIndex.Levels(63, 64));
        assertEquals(2, found.size());
        assertEquals(70 - 8, found.get(0).below.minY());
        assertEquals(64 - 1 - 8 - 8, found.get(1).below.minY());
    }

    @Test
    void theRecordingChunksCoverEveryStartWithinReach() {
        for (int size = 1; size <= 9; size++) {
            int[] at = VanillaStructureIndex.recorders(-3, -3 + size - 1);
            assertTrue(at.length <= 3, size + " chunks need " + at.length);
            for (int c = -3 - VanillaStructureIndex.REACH; c <= -3 + size - 1 + VanillaStructureIndex.REACH; c++) {
                boolean recorded = false;
                for (int r : at) {
                    recorded |= Math.abs(r - c) <= VanillaStructureIndex.RECORDED;
                }
                assertTrue(recorded, "chunk " + c + " beside " + size + " chunks");
            }
        }
    }
}
