package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * What a capture finds in its area besides blocks. Each living creature becomes a place where one
 * like it arrives once; a creature with its riders becomes one place. Everything else is only
 * counted.
 */
public final class CapturedCreatures {

    /** The names that a capture gives. Owned here; a new capture replaces the places with these names. */
    private static final String NAME = "captured_";
    private static final Pattern NAMES = Pattern.compile(NAME + "[0-9]+");

    private final List<CreaturePlace> places = new ArrayList<>();
    private final List<String> refused = new ArrayList<>();
    /** The creatures that the places hold, riders included. */
    private final Set<Entity> saved = new HashSet<>();
    private int leftOut;
    private int others;

    private CapturedCreatures() {
    }

    /**
     * Looks at the entities in a box of loaded land; players do not count.
     *
     * @param save whether creatures become places, or are only counted
     */
    static CapturedCreatures in(World world, Box box, boolean save) {
        CapturedCreatures found = new CapturedCreatures();
        AxisAlignedBB area = new AxisAlignedBB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        List<EntityLiving> inside = new ArrayList<>();
        List<EntityLiving> lowest = new ArrayList<>();
        for (Entity e : world.getEntitiesWithinAABB(Entity.class, area)) {
            if (world.getEntityByID(e.getEntityId()) != e) {
                continue; // a body part of a large creature, such as a dragon of Ice and Fire, which never joined the world
            }
            if (e instanceof EntityLiving) {
                inside.add((EntityLiving) e);
                if (!(e.getRidingEntity() instanceof EntityLiving) && box.contains(MathHelper.floor(e.posX), box.minY(), MathHelper.floor(e.posZ))) {
                    lowest.add((EntityLiving) e);
                }
            } else if (!(e instanceof EntityPlayer)) {
                found.others++;
            }
        }
        if (save) {
            lowest.sort(Comparator.<EntityLiving>comparingDouble(e -> e.posY).thenComparingDouble(e -> e.posZ).thenComparingDouble(e -> e.posX));
            lowest.forEach(e -> found.save(e, box));
        }
        inside.removeAll(found.saved);
        found.leftOut = inside.size();
        if (save) {
            inside.removeAll(lowest); // those have their own line
            inside.forEach(e -> found.refuse(e, "stands beside the area, or could not be saved together with what it rides"));
        }
        return found;
    }

    private void save(EntityLiving creature, Box box) {
        ResourceLocation id = EntityList.getKey(creature);
        if (id == null || !creature.isEntityAlive()) {
            refuse(creature, id == null ? "has no id" : "is dying");
            return;
        }
        List<String> problems = new ArrayList<>();
        List<Entity> stack = new ArrayList<>();
        String text;
        try {
            text = CreatureData.textOf(dataOf(creature, stack), problems);
        } catch (RuntimeException | LinkageError e) { // code of another mod, mostly wrapped by the game; the other creatures can still be saved
            refuse(creature, "could not be saved: " + (e.getCause() == null ? e : e.getCause()));
            return;
        }
        if (text == null) {
            refuse(creature, String.join("; ", problems));
            return;
        }
        saved.addAll(stack);
        CreatureSet once = CreatureSet.once().group(1, CreatureEntry.of(id).data(text).withoutExtras()).build();
        places.add(new CreaturePlace(NAME + (places.size() + 1), MathHelper.floor(creature.posX) - box.minX(), layer(creature.posY, box) - box.minY(),
                MathHelper.floor(creature.posZ) - box.minZ(), creature.getHorizontalFacing().getHorizontalIndex(), once));
    }

    /** The layer of the box for feet at that height: on a slab or soul sand it is the block above, not the one they are in. */
    static int layer(double feet, Box box) {
        return Math.min(Math.max(MathHelper.floor(feet + 0.5), box.minY()), box.maxY());
    }

    private void refuse(EntityLiving creature, String why) {
        ResourceLocation id = EntityList.getKey(creature);
        refused.add((id == null ? creature.getClass().getName() : id) + " at " + MathHelper.floor(creature.posX) + " " + MathHelper.floor(creature.posY) + " "
                + MathHelper.floor(creature.posZ) + " " + why);
    }

    /** All data of a creature, with that of its living riders; the game would also write other riders. */
    private static NBTTagCompound dataOf(EntityLiving creature, List<Entity> stack) {
        stack.add(creature);
        NBTTagCompound data = creature.writeToNBT(new NBTTagCompound());
        List<NBTTagCompound> riders = new ArrayList<>();
        for (Entity rider : creature.getPassengers()) {
            ResourceLocation id = rider instanceof EntityLiving && rider.isEntityAlive() ? EntityList.getKey(rider) : null;
            if (id != null) {
                NBTTagCompound own = dataOf((EntityLiving) rider, stack);
                CreatureData.name(own, id);
                riders.add(own);
            }
        }
        CreatureData.seat(data, riders);
        return data;
    }

    /** The declarations with these places instead of the ones an earlier capture gave them. */
    Declarations putInto(Declarations before) {
        return replace(before, places);
    }

    static Declarations replace(Declarations before, List<CreaturePlace> places) {
        List<CreaturePlace> all = new ArrayList<>(before.creatures());
        all.removeIf(CapturedCreatures::isCaptured);
        all.addAll(places);
        return before.withCreatures(all);
    }

    /** Whether a capture made that place. */
    public static boolean isCaptured(CreaturePlace place) {
        return NAMES.matcher(place.name()).matches();
    }

    /** The new places, in template positions. */
    public List<CreaturePlace> places() {
        return places;
    }

    /** What was left out although it is a creature and should be saved, one line each. */
    public List<String> refused() {
        return refused;
    }

    /** How many creatures the places hold, riders included. */
    public int saved() {
        return saved.size();
    }

    /** What stayed out, as text for people, such as "2 creatures and 1 other entity left out". */
    public String leftOut() {
        return leftOut(leftOut, others);
    }

    static String leftOut(int creatures, int others) {
        return creatures + (creatures == 1 ? " creature" : " creatures") + " and " + others + (others == 1 ? " other entity" : " other entities") + " left out";
    }
}
