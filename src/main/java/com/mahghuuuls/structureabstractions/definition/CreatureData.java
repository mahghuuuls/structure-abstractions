package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.nbt.JsonToNBT;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTException;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

/**
 * The data an author gives a creature, written as {@code /summon} takes it. The one owner of which
 * of its keys belong to one single creature or spot and so cannot be given to every creature of a
 * place.
 */
final class CreatureData {

    /** The most characters of a text. */
    static final int MAX_LENGTH = 65_536;
    /** The most levels of compounds and lists inside each other, the outermost one included. */
    static final int MAX_DEPTH = 64;

    private static final String RIDERS = "Passengers";
    private static final String ID = "id";
    /** Where one creature is and which one it is. */
    private static final List<String> OF_ONE_CREATURE = Collections.unmodifiableList(Arrays.asList(
            "Pos", "Motion", "Rotation", "UUIDMost", "UUIDLeast", "UUID", "Dimension"));

    private CreatureData() {
    }

    /**
     * Reads a text, with its limits checked before the game's own reader sees it, because that one
     * goes one call deeper for each level.
     *
     * @param dropped gets the names of the keys that were left out
     * @return the data without those keys, or null when a problem was added
     */
    @Nullable
    static NBTTagCompound read(String text, Set<String> dropped, List<String> problems) {
        if (text.length() > MAX_LENGTH) {
            problems.add("has data of " + text.length() + " characters; the most is " + MAX_LENGTH);
            return null;
        }
        if (depth(text) > MAX_DEPTH) {
            problems.add("has data nested in more than " + MAX_DEPTH + " levels");
            return null;
        }
        NBTTagCompound data;
        try {
            data = JsonToNBT.getTagFromJson(text);
        } catch (NBTException | RuntimeException e) {
            problems.add("has data that cannot be read: " + e.getMessage());
            return null;
        }
        if (data.hasKey(ID)) {
            // Its kind is given beside the data; a rider has it only here.
            data.removeTag(ID);
            dropped.add(ID);
        }
        return clean(data, dropped, problems) ? data : null;
    }

    /** How many levels the text opens inside each other, up to the first mistake in it. */
    private static int depth(String text) {
        int depth = 0;
        int deepest = 0;
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted && c == '\\') {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && (c == '{' || c == '[')) {
                deepest = Math.max(deepest, ++depth);
            } else if (!quoted && (c == '}' || c == ']')) {
                depth--;
            }
        }
        return deepest;
    }

    private static boolean clean(NBTTagCompound data, Set<String> dropped, List<String> problems) {
        for (String key : OF_ONE_CREATURE) {
            if (data.hasKey(key)) {
                data.removeTag(key);
                dropped.add(key);
            }
        }
        if (!data.hasKey(RIDERS)) {
            return true;
        }
        NBTBase riders = data.getTag(RIDERS);
        if (!(riders instanceof NBTTagList) || ((NBTTagList) riders).tagCount() > 0 && ((NBTTagList) riders).getTagType() != Constants.NBT.TAG_COMPOUND) {
            problems.add("has " + RIDERS + " that are not a list of creatures");
            return false;
        }
        for (NBTBase rider : (NBTTagList) riders) {
            if (!((NBTTagCompound) rider).hasKey(ID, Constants.NBT.TAG_STRING)) {
                problems.add("has a rider without an \"" + ID + "\"");
                return false;
            }
            if (!clean((NBTTagCompound) rider, dropped, problems)) {
                return false;
            }
        }
        return true;
    }

    /** What arrives of a kind with data that was read here, with its riders and their riders. */
    static CreatureBody body(ResourceLocation id, NBTTagCompound data) {
        NBTTagCompound own = data.copy();
        own.removeTag(ID);
        own.removeTag(RIDERS);
        List<CreatureBody> riders = new ArrayList<>();
        for (NBTBase rider : data.getTagList(RIDERS, Constants.NBT.TAG_COMPOUND)) {
            riders.add(body(new ResourceLocation(((NBTTagCompound) rider).getString(ID)), (NBTTagCompound) rider));
        }
        return new CreatureBody(id, own, riders);
    }
}
