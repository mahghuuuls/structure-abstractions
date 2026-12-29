package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import net.minecraft.nbt.JsonToNBT;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTException;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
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

    /** What more belongs to one creature, to its moment or to the game it was made in, when everything is taken from a living one. */
    private static final List<String> OF_ITS_LIFE = Collections.unmodifiableList(Arrays.asList(
            "Health", "AbsorptionAmount", "Attributes", "HurtTime", "HurtByTimestamp", "DeathTime", "HurtBy", "Anger", "InLove",
            "Fire", "Air", "FallDistance", "OnGround", "FallFlying", "PortalCooldown", "Leashed", "Leash", "ForgeData", "ForgeCaps",
            // Timers after which a creature starves, changes, vanishes or explodes.
            "LifeTicks", "ConversionTime", "SkeletonTrapTime", "SpellTicks", "Invul", "ignited", "WillExplode",
            // What only an owner makes sense of: without one, a wolf would walk about sitting, and a dragon would be tame but obey nobody.
            "Sitting", "Command", "TamedDragon", "TamingPlayer", "TamingLevel", "CrystalBound",
            // Spots in the world: of a shulker, a vex, and the homes that creatures of Ice and Fire fly back to.
            "APX", "APY", "APZ", "BoundX", "BoundY", "BoundZ",
            "HasHomePosition", "HomeAreaX", "HomeAreaY", "HomeAreaZ", "HomeDimension", "HomePos", "ReturningHome", "WormHome"));

    /** Names of another creature, a player or a nest, such as an owner: a copy would follow the owner of the first one. */
    private static final Pattern OF_SOMEBODY_ELSE = Pattern.compile("(.*UUID|LoveCause|ConversionPlayer)(Most|Least)?");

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

    /**
     * The text for a creature like one that lives, from everything that the game saves of it.
     *
     * @param saved its data; riders are in it as in a text, each with its id
     * @return the text, or null when a problem was added
     */
    @Nullable
    static String textOf(NBTTagCompound saved, List<String> problems) {
        NBTTagCompound data = saved.copy();
        if (!clean(data, new HashSet<>(), problems)) {
            return null;
        }
        forgetLife(data);
        String text = data.toString();
        NBTTagCompound again = read(text, new HashSet<>(), problems);
        if (again == null) {
            return null;
        }
        if (!NBTUtil.areNBTEquals(data, again, true)) {
            problems.add("has data that is not the same when it is read again");
            return null;
        }
        return text;
    }

    private static void forgetLife(NBTTagCompound data) {
        OF_ITS_LIFE.forEach(data::removeTag);
        new ArrayList<>(data.getKeySet()).stream().filter(key -> OF_SOMEBODY_ELSE.matcher(key).matches()).forEach(data::removeTag);
        data.getTagList(RIDERS, Constants.NBT.TAG_COMPOUND).forEach(rider -> forgetLife((NBTTagCompound) rider));
    }

    /** Puts riders into the data of what they ride. */
    static void seat(NBTTagCompound mount, List<NBTTagCompound> riders) {
        mount.removeTag(RIDERS);
        if (!riders.isEmpty()) {
            NBTTagList list = new NBTTagList();
            riders.forEach(list::appendTag);
            mount.setTag(RIDERS, list);
        }
    }

    /** Writes the kind of a rider into its data. */
    static void name(NBTTagCompound rider, ResourceLocation id) {
        rider.setString(ID, id.toString());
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
