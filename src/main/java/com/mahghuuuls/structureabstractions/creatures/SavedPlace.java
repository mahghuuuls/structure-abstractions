package com.mahghuuuls.structureabstractions.creatures;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

import com.mahghuuuls.structureabstractions.definition.CreaturePlace;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/** One creature place of a structure in the world, as its chunk keeps it: where it is, whose it is, and its {@link PlaceState}. */
final class SavedPlace {

    /** The name in the placement's template, with its number when the template is joined from pieces. */
    final String name;
    final int x;
    final int y;
    final int z;
    /** South 0, west 1, north 2, east 3. */
    final int facing;
    final long placement;
    final ResourceLocation type;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;
    final PlaceState state;

    /** Why nothing arrived at the last try. */
    enum Waits {
        NOTHING, PEACEFUL, NO_ROOM, REFUSED
    }

    /** Not saved: the server tick before which it is left alone after a try that failed. */
    long notBefore;
    /** Not saved. */
    Waits waits = Waits.NOTHING;
    /** Not saved: since which server tick a living creature is not where it should be. */
    final Map<UUID, Long> missing = new HashMap<>();
    /** Not saved: it waits in the queue of {@link CreaturePlaces}. */
    boolean queued;

    private SavedPlace(String name, int x, int y, int z, int facing, long placement, ResourceLocation type, int anchorX, int anchorY, int anchorZ, PlaceState state) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.facing = facing;
        this.placement = placement;
        this.type = type;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        this.state = state;
    }

    /** @param turned the place in the template turned as the placement is, relative to its anchor */
    static SavedPlace of(Placement p, CreaturePlace turned) {
        return new SavedPlace(turned.name(), p.anchorX() + turned.x(), p.anchorY() + turned.y(), p.anchorZ() + turned.z(), turned.facingIndex(), p.id(),
                p.structureType(), p.anchorX(), p.anchorY(), p.anchorZ(), new PlaceState());
    }

    /** Whether the record is the structure this place belongs to: after a crash the game can give a number a second time. */
    boolean belongsTo(Placement p) {
        return p.id() == placement && p.structureType().equals(type) && p.anchorX() == anchorX && p.anchorY() == anchorY && p.anchorZ() == anchorZ;
    }

    /** Names a structure for good: after a crash the game can give its number to another one. */
    static String structure(Placement p) {
        return structure(p.id(), p.structureType(), p.anchorX(), p.anchorY(), p.anchorZ());
    }

    String structure() {
        return structure(placement, type, anchorX, anchorY, anchorZ);
    }

    private static String structure(long id, ResourceLocation type, int x, int y, int z) {
        return id + " " + type + " " + x + " " + y + " " + z;
    }

    boolean sameStructure(SavedPlace o) {
        return placement == o.placement && type.equals(o.type) && anchorX == o.anchorX && anchorY == o.anchorY && anchorZ == o.anchorZ;
    }

    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setString("name", name);
        t.setIntArray("pos", new int[] { x, y, z });
        t.setByte("facing", (byte) facing);
        t.setLong("placement", placement);
        t.setString("type", type.toString());
        t.setIntArray("anchor", new int[] { anchorX, anchorY, anchorZ });
        synchronized (state) {
            t.setInteger("made", state.made());
            t.setInteger("next", state.nextNumber());
            t.setInteger("group", state.group());
            t.setIntArray("rest", state.rest());
            t.setIntArray("living", state.living());
            t.setIntArray("owed", state.owed());
            t.setInteger("wait", state.waits());
        }
        return t;
    }

    /** The place, or null when the data is not one. */
    @Nullable
    static SavedPlace read(NBTTagCompound t) {
        int[] pos = t.getIntArray("pos");
        int[] anchor = t.getIntArray("anchor");
        if (pos.length != 3 || anchor.length != 3 || !t.hasKey("type", Constants.NBT.TAG_STRING)) {
            return null;
        }
        return new SavedPlace(t.getString("name"), pos[0], pos[1], pos[2], t.getByte("facing"), t.getLong("placement"), new ResourceLocation(t.getString("type")),
                anchor[0], anchor[1], anchor[2], new PlaceState(t.getInteger("made"), t.getInteger("next"), t.getInteger("group"), t.getIntArray("rest"),
                        t.getIntArray("living"), t.getIntArray("owed"), t.getInteger("wait")));
    }
}
