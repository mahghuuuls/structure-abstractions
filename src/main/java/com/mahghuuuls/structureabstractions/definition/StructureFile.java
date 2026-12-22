package com.mahghuuuls.structureabstractions.definition;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;

/**
 * What a vanilla structure file holds, read in one pass and brought up to the game's present data
 * version. The game's own reader makes about 400 bytes of objects for each entry of the block
 * list, so the list is kept as numbers here. Only lengths are worked out here: every other tag is
 * copied as it is and made by the game's own reader.
 */
final class StructureFile {

    private static final String BLOCKS = "blocks";
    private static final int END = 0;
    /** The game's own limit for tags inside tags. */
    private static final int MAX_DEPTH = 512;
    /** The numbers kept for each entry of the block list: x, y, z and the place in the palette, -1 when it has no valid position. */
    private static final int NUMBERS = 4;

    private final DataInputStream in;
    private final byte[] buffer = new byte[4096];
    private NBTTagCompound rest = new NBTTagCompound();
    private int[] entries = new int[NUMBERS * 256];
    private int count;
    private final Map<Integer, NBTTagCompound> tileData = new LinkedHashMap<>();

    private StructureFile(DataInputStream in) {
        this.in = in;
    }

    static StructureFile read(InputStream file, DefinitionEnvironment env) throws IOException {
        StructureFile f = new StructureFile(new DataInputStream(new BufferedInputStream(new GZIPInputStream(file))));
        f.readRoot();
        f.update(env);
        return f;
    }

    /** Everything but the block list. */
    NBTTagCompound rest() {
        return rest;
    }

    /** The number of entries in the block list. */
    int count() {
        return count;
    }

    int x(int entry) {
        return entries[entry * NUMBERS];
    }

    int y(int entry) {
        return entries[entry * NUMBERS + 1];
    }

    int z(int entry) {
        return entries[entry * NUMBERS + 2];
    }

    /** The entry's place in the palette, negative when the entry is malformed. */
    int state(int entry) {
        return entries[entry * NUMBERS + 3];
    }

    @Nullable
    NBTTagCompound tileData(int entry) {
        return tileData.get(entry);
    }

    private void readRoot() throws IOException {
        if (in.readByte() != Constants.NBT.TAG_COMPOUND) {
            throw new IOException("Root tag must be a named compound tag");
        }
        in.readUTF();
        for (int type = in.readByte(); type != END; type = in.readByte()) {
            String name = in.readUTF();
            if (BLOCKS.equals(name)) {
                readBlocks(type);
            } else {
                rest.setTag(name, tag(type, name, 1).getTag(name));
            }
        }
    }

    private void readBlocks(int type) throws IOException {
        // As in the game's own data, a second list of the same name replaces the first.
        count = 0;
        tileData.clear();
        if (type != Constants.NBT.TAG_LIST) {
            pass(type, 1, null);
            return;
        }
        int of = in.readByte();
        int length = listLength(of);
        for (int i = 0; i < length; i++) {
            if (of == Constants.NBT.TAG_COMPOUND) {
                readEntry();
            } else {
                pass(of, 2, null);
            }
        }
    }

    private void readEntry() throws IOException {
        int[] pos = null;
        int state = 0;
        NBTTagCompound tile = null;
        for (int type = in.readByte(); type != END; type = in.readByte()) {
            String name = in.readUTF();
            switch (name) {
                case "pos":
                    pos = readPosition(type);
                    break;
                case "state":
                    state = type == Constants.NBT.TAG_INT ? in.readInt() : tag(type, name, 3).getInteger(name);
                    break;
                case "nbt":
                    NBTTagCompound holder = tag(type, name, 3);
                    tile = type == Constants.NBT.TAG_COMPOUND ? holder.getCompoundTag(name) : null;
                    break;
                default:
                    pass(type, 3, null);
                    break;
            }
        }
        if ((count + 1) * NUMBERS > entries.length) {
            // Grows with what was really read, so a wrong length in the file reserves nothing.
            entries = Arrays.copyOf(entries, entries.length * 2);
        }
        if (tile != null) {
            tileData.put(count, tile);
        }
        set(count++, pos, state);
    }

    private void set(int entry, @Nullable int[] pos, int state) {
        for (int i = 0; i < 3; i++) {
            entries[entry * NUMBERS + i] = pos == null ? 0 : pos[i];
        }
        entries[entry * NUMBERS + 3] = pos == null ? -1 : state;
    }

    /** The three numbers of a position, or null when the tag is anything else. */
    @Nullable
    private int[] readPosition(int type) throws IOException {
        if (type != Constants.NBT.TAG_LIST) {
            pass(type, 3, null);
            return null;
        }
        int of = in.readByte();
        int length = listLength(of);
        if (of == Constants.NBT.TAG_INT && length == 3) {
            return new int[] {in.readInt(), in.readInt(), in.readInt()};
        }
        for (int i = 0; i < length; i++) {
            pass(of, 4, null);
        }
        return null;
    }

    /**
     * Gives the game's updater the file without the blocks that have no tile entity data. The game
     * changes only tile entity and entity data in a structure file, so those blocks need no update.
     */
    private void update(DefinitionEnvironment env) throws IOException {
        if (!rest.hasKey("DataVersion", Constants.NBT.TAG_ANY_NUMERIC)) {
            // Same default as vanilla's TemplateManager for files saved before data versions existed.
            rest.setInteger("DataVersion", 500);
        }
        NBTTagList list = new NBTTagList();
        for (Map.Entry<Integer, NBTTagCompound> e : tileData.entrySet()) {
            NBTTagCompound entry = new NBTTagCompound();
            NBTTagList pos = new NBTTagList();
            pos.appendTag(new NBTTagInt(x(e.getKey())));
            pos.appendTag(new NBTTagInt(y(e.getKey())));
            pos.appendTag(new NBTTagInt(z(e.getKey())));
            entry.setTag("pos", pos);
            entry.setInteger("state", state(e.getKey()));
            entry.setTag("nbt", e.getValue());
            list.appendTag(entry);
        }
        rest.setTag(BLOCKS, list);
        rest = env.updateStructureNbt(rest);
        NBTTagList updated = rest.getTagList(BLOCKS, Constants.NBT.TAG_COMPOUND);
        if (updated.tagCount() != tileData.size()) {
            throw new IOException("the update to the present data version changed the number of blocks");
        }
        int i = 0;
        for (Map.Entry<Integer, NBTTagCompound> e : tileData.entrySet()) {
            NBTTagCompound entry = updated.getCompoundTagAt(i++);
            e.setValue(entry.hasKey("nbt", Constants.NBT.TAG_COMPOUND) ? entry.getCompoundTag("nbt") : null);
        }
        rest.removeTag(BLOCKS);
    }

    /** The tag whose type and name were read last, alone in a compound, as the game's own reader makes it. */
    private NBTTagCompound tag(int type, String name, int depth) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream copy = new DataOutputStream(bytes);
        copy.writeByte(Constants.NBT.TAG_COMPOUND);
        copy.writeUTF("");
        copy.writeByte(type);
        copy.writeUTF(name);
        pass(type, depth, copy);
        copy.writeByte(END);
        return CompressedStreamTools.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    /** Goes past the content of a tag of that type, and copies it when there is somewhere to copy it to. */
    private void pass(int type, int depth, @Nullable DataOutputStream copy) throws IOException {
        if (depth > MAX_DEPTH && (type == Constants.NBT.TAG_LIST || type == Constants.NBT.TAG_COMPOUND)) {
            throw new IOException("more than " + MAX_DEPTH + " tags inside each other");
        }
        switch (type) {
            case Constants.NBT.TAG_BYTE:
                passBytes(1, copy);
                break;
            case Constants.NBT.TAG_SHORT:
                passBytes(2, copy);
                break;
            case Constants.NBT.TAG_INT:
            case Constants.NBT.TAG_FLOAT:
                passBytes(4, copy);
                break;
            case Constants.NBT.TAG_LONG:
            case Constants.NBT.TAG_DOUBLE:
                passBytes(8, copy);
                break;
            case Constants.NBT.TAG_BYTE_ARRAY:
                passBytes(passLength(copy), copy);
                break;
            case Constants.NBT.TAG_INT_ARRAY:
                passBytes(4L * passLength(copy), copy);
                break;
            case Constants.NBT.TAG_LONG_ARRAY:
                passBytes(8L * passLength(copy), copy);
                break;
            case Constants.NBT.TAG_STRING:
                passText(copy);
                break;
            case Constants.NBT.TAG_LIST:
                int of = passByte(copy);
                int length = listLength(of);
                if (copy != null) {
                    copy.writeInt(length);
                }
                for (int i = 0; i < length; i++) {
                    pass(of, depth + 1, copy);
                }
                break;
            case Constants.NBT.TAG_COMPOUND:
                for (int inner = passByte(copy); inner != END; inner = passByte(copy)) {
                    passText(copy);
                    pass(inner, depth + 1, copy);
                }
                break;
            default:
                throw new IOException("unknown tag type " + type);
        }
    }

    private int listLength(int of) throws IOException {
        int length = in.readInt();
        if (length < 0 || of == END && length > 0) {
            throw new IOException("a list with a wrong length or type");
        }
        return length;
    }

    private int passLength(@Nullable DataOutputStream copy) throws IOException {
        int length = in.readInt();
        if (length < 0) {
            throw new IOException("an array with a wrong length");
        }
        if (copy != null) {
            copy.writeInt(length);
        }
        return length;
    }

    private int passByte(@Nullable DataOutputStream copy) throws IOException {
        int value = in.readByte();
        if (copy != null) {
            copy.writeByte(value);
        }
        return value;
    }

    private void passText(@Nullable DataOutputStream copy) throws IOException {
        int length = in.readUnsignedShort();
        if (copy != null) {
            copy.writeShort(length);
        }
        passBytes(length, copy);
    }

    private void passBytes(long length, @Nullable DataOutputStream copy) throws IOException {
        for (long left = length; left > 0;) {
            int now = (int) Math.min(left, buffer.length);
            in.readFully(buffer, 0, now);
            if (copy != null) {
                copy.write(buffer, 0, now);
            }
            left -= now;
        }
    }
}
