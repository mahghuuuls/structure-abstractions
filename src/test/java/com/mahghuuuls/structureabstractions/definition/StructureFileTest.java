package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.GZIPOutputStream;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagByteArray;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.datafix.DataFixer;
import net.minecraft.util.datafix.DataFixesManager;
import net.minecraft.util.datafix.FixTypes;

/** Structure files are read as release 1.2.0 read them, and damaged ones are refused. */
class StructureFileTest {

    private static final ResourceLocation ID = new ResourceLocation("test:file");
    private static DataFixer fixer;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
        fixer = DataFixesManager.createFixer();
    }

    /** One file; every block name is known, "chest" and "furnace" keep data, and the game's own updater runs. */
    private static final class One implements DefinitionEnvironment, TemplateFiles {
        private final byte[] structure;
        @Nullable
        private final byte[] sidecar;
        private final Map<String, IBlockState> states = new HashMap<>();

        One(byte[] structure, @Nullable byte[] sidecar) {
            this.structure = structure;
            this.sidecar = sidecar;
        }

        @Override
        public InputStream open(ResourceLocation template, String ending) {
            byte[] bytes = ending.equals(STRUCTURE) ? structure : sidecar;
            return bytes == null ? null : new ByteArrayInputStream(bytes);
        }

        @Override
        public String place(ResourceLocation template, String ending) {
            return "file" + ending;
        }

        @Override
        public NBTTagCompound updateStructureNbt(NBTTagCompound nbt) {
            // Works on a copy, so only the answer is up to date and not what was given.
            return fixer.process(FixTypes.STRUCTURE, nbt.copy());
        }

        @Override
        public IBlockState resolveBlock(String name, Map<String, String> properties) {
            String text = name + properties;
            return states.computeIfAbsent(text, k -> (IBlockState) Proxy.newProxyInstance(IBlockState.class.getClassLoader(),
                    new Class<?>[] {IBlockState.class}, (proxy, method, args) -> method.getName().equals("toString") ? text
                            : method.getName().equals("hashCode") ? (Object) text.hashCode() : (Object) (proxy == args[0])));
        }

        @Override
        public boolean isAir(IBlockState state) {
            return state.toString().startsWith("minecraft:air");
        }

        @Override
        public boolean hasTileEntity(IBlockState state) {
            return !state.toString().startsWith("minecraft:stone{");
        }

        @Override
        public boolean biomeExists(ResourceLocation biome) {
            return true;
        }

        @Override
        public boolean biomeTypeExists(String typeName) {
            return true;
        }

        @Override
        public String dimensionType(int dimension) {
            return null;
        }

        @Override
        public boolean dimensionTypeExists(String name) {
            return true;
        }

        @Override
        public String lootTableProblem(ResourceLocation table, String json) {
            return null;
        }

        /** The game's creatures are there, those of "gone" are not. */
        @Override
        public CreatureKind creatureKind(ResourceLocation id) {
            return !id.getNamespace().equals("minecraft") ? CreatureKind.UNKNOWN
                    : id.getPath().equals("armor_stand") || id.getPath().equals("item_frame") ? CreatureKind.OTHER : CreatureKind.CREATURE;
        }
    }

    /**
     * Reads the file with the present reader and with that of 1.2.0 and compares everything.
     *
     * @return the template, or null when both refuse the file
     */
    @Nullable
    static Template same(String what, byte[] structure, @Nullable byte[] sidecar) {
        One env = new One(structure, sidecar);
        OldTemplateReader.Result old = OldTemplateReader.load(ID, env, env);
        TemplateReader.Result now = TemplateReader.load(ID, env, env);
        assertEquals(old.template == null, now.template == null, what + ": " + old.problems + " / " + now.problems);
        assertEquals(old.problems.isEmpty(), now.problems.isEmpty(), what);
        if (now.template == null) {
            return null;
        }
        assertEquals(old.notes, now.notes, what);
        assertEquals(old.template.blocks.size(), now.template.blocks().size(), what);
        int i = 0;
        for (TemplateBlock b : now.template.blocks()) {
            TemplateBlock o = old.template.blocks.get(i);
            assertTrue(b.x() == o.x() && b.y() == o.y() && b.z() == o.z() && b.state() == o.state() && b.air() == o.air()
                    && java.util.Objects.equals(b.tileData(), o.tileData()), what + ": block " + i + " is " + TemplateBlocksTest.text(b) + ", was "
                            + TemplateBlocksTest.text(o));
            i++;
        }
        assertEquals(old.template.identity, now.template.identity(), what);
        return now.template;
    }

    /** Compares every structure file under a folder, with its sidecar when it has one; the number of files both readers accept. */
    static int sameFolder(File folder) throws IOException {
        int accepted = 0;
        for (File f : new TreeSet<>(Arrays.asList(folder.listFiles()))) {
            if (f.isDirectory()) {
                accepted += sameFolder(f);
            } else if (f.getName().endsWith(TemplateFiles.STRUCTURE)) {
                File sidecar = new File(f.getPath().replace(TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR));
                accepted += same(f.getPath(), Files.readAllBytes(f.toPath()), sidecar.isFile() ? Files.readAllBytes(sidecar.toPath()) : null) == null ? 0 : 1;
            }
        }
        return accepted;
    }

    private static byte[] pack(byte[] plain, int length) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (OutputStream zip = new GZIPOutputStream(out)) {
            zip.write(plain, 0, length);
        }
        return out.toByteArray();
    }

    private static byte[] plain(NBTTagCompound nbt) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CompressedStreamTools.write(nbt, new DataOutputStream(out));
        return out.toByteArray();
    }

    private static NBTTagList ints(int... values) {
        NBTTagList list = new NBTTagList();
        for (int v : values) {
            list.appendTag(new NBTTagInt(v));
        }
        return list;
    }

    private static NBTTagCompound block(int x, int y, int z, int state, @Nullable NBTTagCompound data) {
        NBTTagCompound entry = new NBTTagCompound();
        entry.setTag("pos", ints(x, y, z));
        entry.setInteger("state", state);
        if (data != null) {
            entry.setTag("nbt", data);
        }
        return entry;
    }

    /** A 4 by 3 by 4 file of stone, a chest and air. */
    private static NBTTagCompound file(@Nullable Integer dataVersion, NBTTagCompound... blocks) {
        NBTTagCompound nbt = new NBTTagCompound();
        if (dataVersion != null) {
            nbt.setInteger("DataVersion", dataVersion);
        }
        nbt.setTag("size", ints(4, 3, 4));
        NBTTagList palette = new NBTTagList();
        for (String name : new String[] {"minecraft:stone", "minecraft:chest", "minecraft:air"}) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("Name", name);
            palette.appendTag(entry);
        }
        NBTTagCompound facing = new NBTTagCompound();
        facing.setString("facing", "east");
        palette.getCompoundTagAt(1).setTag("Properties", facing);
        nbt.setTag("palette", palette);
        NBTTagList list = new NBTTagList();
        for (NBTTagCompound b : blocks) {
            list.appendTag(b);
        }
        nbt.setTag("blocks", list);
        nbt.setTag("entities", new NBTTagList());
        nbt.setString("author", "someone");
        return nbt;
    }

    /** Block data with a tag of every type, lists of lists and an empty list. */
    private static NBTTagCompound everyTag() {
        NBTTagCompound c = new NBTTagCompound();
        c.setString("id", "minecraft:chest");
        c.setByte("byte", (byte) -3);
        c.setShort("short", (short) 300);
        c.setInteger("int", -70000);
        c.setLong("long", 1L << 40);
        c.setFloat("float", 0.5F);
        c.setDouble("double", -0.25);
        c.setTag("bytes", new NBTTagByteArray(new byte[5000]));
        c.setTag("ints", new NBTTagIntArray(new int[] {1, -2, 3}));
        c.setTag("longs", new net.minecraft.nbt.NBTTagLongArray(new long[] {5L, -6L}));
        c.setString("text", "\u00e9\u20ac end");
        NBTTagList outer = new NBTTagList();
        outer.appendTag(ints(1, 2));
        outer.appendTag(new NBTTagList());
        NBTTagList words = new NBTTagList();
        words.appendTag(new NBTTagString("a"));
        outer.appendTag(words);
        c.setTag("lists", outer);
        NBTTagCompound inner = new NBTTagCompound();
        inner.setTag("deep", c.copy());
        c.setTag("inner", inner);
        return c;
    }

    @Test
    void everyTemplateOfThePilotIsReadAsBefore() throws IOException {
        assertTrue(sameFolder(new File("src/pilot/resources")) >= 10, "the pilot has usable templates");
    }

    @Test
    void blockDataOfEveryKindIsKept() throws IOException {
        NBTTagCompound data = everyTag();
        byte[] plain = plain(file(1343, block(0, 0, 0, 0, null), block(1, 0, 0, 1, data), block(1, 1, 0, 2, null)));
        Template t = same("every tag", pack(plain, plain.length), null);
        assertNotNull(t);
        assertEquals(data, t.blocks().in(com.mahghuuuls.structureabstractions.geometry.Box.between(1, 0, 0, 1, 0, 0)).iterator().next().tileData());
    }

    @Test
    void blockDataOfAnOldFileIsUpdatedByTheGame() throws IOException {
        NBTTagCompound old = new NBTTagCompound();
        old.setString("id", "Chest");
        byte[] plain = plain(file(null, block(3, 0, 0, 0, null), block(1, 0, 0, 1, old), block(2, 0, 0, 1, null), block(0, 0, 0, 1, old.copy())));
        Template t = same("old data", pack(plain, plain.length), null);
        assertNotNull(t);
        int updated = 0;
        for (TemplateBlock b : t.blocks()) {
            updated += b.tileData() != null && b.tileData().getString("id").equals("minecraft:chest") ? 1 : 0;
        }
        assertEquals(2, updated, "the game renamed the chest's id in both");
    }

    /** One hand-written block entry after a good one: what the game's own data would answer decides. */
    private interface Entry {
        void write(DataOutputStream out) throws IOException;
    }

    private static byte[] withEntry(boolean blocksFirst, Entry entry) throws IOException {
        byte[] whole = plain(file(1343));
        NBTTagCompound rest = CompressedStreamTools.read(new java.io.DataInputStream(new ByteArrayInputStream(whole)));
        rest.removeTag("blocks");
        byte[] others = plain(rest);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        if (!blocksFirst) {
            out.write(others, 3, others.length - 4);
        }
        out.writeByte(9);
        out.writeUTF("blocks");
        out.writeByte(10);
        out.writeInt(2);
        out.write(plain(block(0, 0, 0, 0, null)), 3, plain(block(0, 0, 0, 0, null)).length - 3);
        entry.write(out);
        out.writeByte(0);
        if (blocksFirst) {
            out.write(others, 3, others.length - 4);
        }
        out.writeByte(0);
        return pack(bytes.toByteArray(), bytes.size());
    }

    private static void position(DataOutputStream out, int type, int... values) throws IOException {
        out.writeByte(9);
        out.writeUTF("pos");
        out.writeByte(type);
        out.writeInt(values.length);
        for (int v : values) {
            if (type == 3) {
                out.writeInt(v);
            } else {
                out.writeShort(v);
            }
        }
    }

    private static void state(DataOutputStream out, int type, int value) throws IOException {
        out.writeByte(type);
        out.writeUTF("state");
        if (type == 1) {
            out.writeByte(value);
        } else if (type == 4) {
            out.writeLong(value);
        } else if (type == 8) {
            out.writeUTF("" + value);
        } else {
            out.writeInt(value);
        }
    }

    @Test
    void unusualEntriesMeanWhatTheyMeantBefore() throws IOException {
        Map<String, Entry> usable = new java.util.LinkedHashMap<>();
        usable.put("state first", o -> {
            state(o, 3, 2);
            position(o, 3, 1, 1, 1);
        });
        usable.put("no state is the first", o -> position(o, 3, 1, 1, 1));
        usable.put("a state as a byte", o -> {
            position(o, 3, 1, 1, 1);
            state(o, 1, 1);
        });
        usable.put("a state as a long", o -> {
            position(o, 3, 1, 1, 1);
            state(o, 4, 1);
        });
        usable.put("a state as a text is the first", o -> {
            position(o, 3, 1, 1, 1);
            state(o, 8, 1);
        });
        usable.put("the last of two", o -> {
            position(o, 3, 9, 9, 9);
            state(o, 3, 77);
            position(o, 3, 1, 1, 1);
            state(o, 3, 1);
        });
        usable.put("an unknown tag", o -> {
            o.writeByte(10);
            o.writeUTF("other");
            o.write(plain(everyTag()), 3, plain(everyTag()).length - 3);
            position(o, 3, 1, 1, 1);
        });
        usable.put("data that is no compound", o -> {
            position(o, 3, 1, 1, 1);
            o.writeByte(3);
            o.writeUTF("nbt");
            o.writeInt(5);
        });
        usable.put("the same place twice", o -> {
            position(o, 3, 0, 0, 0);
            state(o, 3, 1);
        });
        Map<String, Entry> refused = new java.util.LinkedHashMap<>();
        refused.put("no position", o -> state(o, 3, 0));
        refused.put("two numbers", o -> position(o, 3, 1, 1));
        refused.put("shorts", o -> position(o, 2, 1, 1, 1));
        refused.put("four numbers", o -> position(o, 3, 1, 1, 1, 1));
        refused.put("a state that is not in the palette", o -> {
            position(o, 3, 1, 1, 1);
            state(o, 3, 3);
        });
        refused.put("a negative state", o -> {
            position(o, 3, 1, 1, 1);
            state(o, 3, -1);
        });
        refused.put("outside", o -> position(o, 3, 1, 3, 1));
        refused.put("far outside", o -> position(o, 3, Integer.MAX_VALUE, -5000, 1 << 13));
        refused.put("data on stone", o -> {
            position(o, 3, 1, 1, 1);
            o.writeByte(10);
            o.writeUTF("nbt");
            o.writeByte(0);
        });
        for (boolean first : new boolean[] {true, false}) {
            for (Map.Entry<String, Entry> e : usable.entrySet()) {
                assertNotNull(same(e.getKey(), withEntry(first, e.getValue()), null), e.getKey());
            }
            for (Map.Entry<String, Entry> e : refused.entrySet()) {
                assertNull(same(e.getKey(), withEntry(first, e.getValue()), null), e.getKey());
            }
        }
    }

    @Test
    void aFileCutAnywhereIsRefused() throws IOException {
        byte[] plain = plain(file(1343, block(0, 0, 0, 0, null), block(1, 0, 0, 1, everyTag())));
        assertNotNull(same("whole", pack(plain, plain.length), null));
        for (int length = 0; length < plain.length; length++) {
            // The long byte array needs no cut at each of its bytes.
            if (length % 50 == 0 || length < 600 || length > plain.length - 600) {
                assertNull(same("cut at " + length, pack(plain, length), null));
            }
        }
        byte[] packed = pack(plain, plain.length);
        for (int length = 0; length < packed.length - 8; length += 7) {
            assertNull(same("packed file cut at " + length, Arrays.copyOf(packed, length), null));
        }
    }

    @Test
    void aWrongByteGivesTheAnswerOfTheGamesOwnReader() throws IOException {
        NBTTagCompound data = new NBTTagCompound();
        data.setString("id", "minecraft:chest");
        data.setTag("Items", ints(4));
        byte[] plain = plain(file(1343, block(0, 0, 0, 0, null), block(1, 0, 0, 1, data)));
        int usable = 0;
        int tooLarge = 0;
        for (int at = 0; at < plain.length; at++) {
            // Every value a tag type can have, 13 and above being unknown, and two far ones.
            for (int value : new int[] {0, 1, 3, 8, 9, 10, 12, 13, 127, 255}) {
                byte[] wrong = plain.clone();
                wrong[at] = (byte) value;
                One env = new One(pack(wrong, wrong.length), null);
                if (TemplateReader.load(ID, env, env).problems.toString().contains("no file above")) {
                    // A wrong byte in the size: 1.2.0 tried to work with a file of millions of columns.
                    tooLarge++;
                    continue;
                }
                usable += same("byte " + at + " is " + value, pack(wrong, wrong.length), null) == null ? 0 : 1;
            }
        }
        assertTrue(usable > 100, "some wrong bytes harm nothing: " + usable);
        assertTrue(tooLarge > 0 && tooLarge < 12 * 10, "only the 12 bytes of the size can do that: " + tooLarge);
    }

    @Test
    void tagsInsideEachOtherHaveTheLimitOfTheGame() throws IOException {
        int accepted = 0;
        int refused = 0;
        for (int depth = 500; depth < 516; depth++) {
            NBTTagCompound nested = new NBTTagCompound();
            nested.setInteger("n", 1);
            for (int i = 1; i < depth; i++) {
                NBTTagCompound outer = new NBTTagCompound();
                outer.setTag("in", nested);
                nested = outer;
            }
            NBTTagCompound inRoot = file(1343, block(0, 0, 0, 0, null));
            inRoot.setTag("other", nested);
            NBTTagCompound data = new NBTTagCompound();
            data.setString("id", "minecraft:chest");
            data.setTag("other", nested);
            NBTTagCompound unused = block(0, 0, 0, 0, null);
            unused.setTag("other", nested);
            for (NBTTagCompound nbt : new NBTTagCompound[] {inRoot, file(1343, block(1, 0, 0, 1, data)), file(1343, unused)}) {
                byte[] plain = plain(nbt);
                if (same(depth + " deep", pack(plain, plain.length), null) == null) {
                    refused++;
                } else {
                    accepted++;
                }
            }
        }
        assertTrue(accepted > 10 && refused > 5, "both sides of the limit were met: " + accepted + " " + refused);
    }

    @Test
    void manyWrongEntriesAreCountedNotListed() throws IOException {
        NBTTagCompound[] blocks = new NBTTagCompound[500];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = block(10 + i, 0, 0, 0, null);
        }
        byte[] plain = plain(file(1343, blocks));
        One env = new One(pack(plain, plain.length), null);
        List<String> problems = TemplateReader.load(ID, env, env).problems;
        assertEquals(11, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("outside its size at 10,0,0"), problems.get(0));
        assertTrue(problems.get(10).contains("490 more wrong block entries"), problems.get(10));
    }

    @Test
    void aFileOfFiveThousandColumnsASideIsRefused() throws IOException {
        for (int[] size : new int[][] {{5000, 3, 4}, {4, 3, 5000}, {4, 257, 4}}) {
            NBTTagCompound nbt = file(1343, block(0, 0, 0, 0, null), block(size[0] - 1, size[1] - 1, size[2] - 1, 0, null));
            nbt.setTag("size", ints(size));
            byte[] plain = plain(nbt);
            One env = new One(pack(plain, plain.length), null);
            TemplateReader.Result r = TemplateReader.load(ID, env, env);
            assertNull(r.template);
            assertEquals(1, r.problems.size());
            assertTrue(r.problems.get(0).contains("no file above 4096 by 4096 columns or 256 blocks of height is read"), r.problems.get(0));
        }
    }

    /** The biggest template of the supported size: a full box of 128 by 64 by 128. */
    @Test
    void aFullBoxOfAMillionBlocksIsRead() throws IOException {
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        NBTTagCompound rest = file(1343);
        rest.removeTag("blocks");
        rest.setTag("size", ints(128, 64, 128));
        byte[] others = plain(rest);
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(new GZIPOutputStream(zipped)))) {
            out.write(others, 0, others.length - 1);
            out.writeByte(9);
            out.writeUTF("blocks");
            out.writeByte(10);
            out.writeInt(1 << 20);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 128; x++) {
                    for (int z = 0; z < 128; z++) {
                        position(out, 3, x, y, z);
                        state(out, 3, (x + y + z) % 3 == 0 ? 1 : 0);
                        out.writeByte(0);
                    }
                }
            }
            out.writeByte(0);
        }
        One env = new One(zipped.toByteArray(), null);
        TemplateReader.Result r = TemplateReader.load(ID, env, env);
        assertEquals(java.util.Collections.emptyList(), r.problems);
        assertEquals(1 << 20, r.template.blocks().size());
        assertEquals(com.mahghuuuls.structureabstractions.geometry.Box.ofSize(0, 0, 0, 128, 64, 128), r.template.blockBounds());
        int part = 0;
        for (TemplateBlock b : r.template.blocks().in(com.mahghuuuls.structureabstractions.geometry.Box.between(8, 0, 8, 23, 0, 23))) {
            assertFalse(b.air());
            part++;
        }
        assertEquals(16 * 16 * 64, part);
    }
}
