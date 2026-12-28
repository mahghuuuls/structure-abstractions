package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;

import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * The creature places of each chunk. They are saved in the same data as the chunk's blocks and
 * creatures, so after a crash a place and what came from it are of the same moment.
 * <p>
 * Kept by the chunk object and forgotten when the game drops that object, not when the chunk
 * unloads: the game tells of the unload before it saves the chunk. So a chunk that was loaded
 * twice can have an old object here for a while; whoever uses a place checks that its chunk
 * object is the one that is loaded. Locked, as the game may save chunks on another thread while
 * the server stops.
 */
final class ChunkPlaces {

    /** Saved-data key on each chunk with places. Owned here; nothing else reads it. */
    static final String TAG = "StructureAbstractionsCreatures";

    private final Map<Object, List<SavedPlace>> places = new WeakHashMap<>();

    /**
     * Adds a place of a part that was just written. A part can be written again after a crash: a
     * place that the chunk already has stays as it is, and those of another structure that had the
     * same number go.
     *
     * @return whether the chunk's places changed
     */
    synchronized boolean add(Object chunk, SavedPlace place) {
        List<SavedPlace> here = places.computeIfAbsent(chunk, c -> new ArrayList<>());
        boolean changed = here.removeIf(p -> p.placement == place.placement && !p.sameStructure(place));
        if (here.stream().noneMatch(p -> p.sameStructure(place) && p.name.equals(place.name))) {
            here.add(place);
            changed = true;
        }
        return changed;
    }

    synchronized void read(Object chunk, NBTTagCompound data) {
        List<SavedPlace> here = new ArrayList<>();
        NBTTagList saved = data.getTagList(TAG, Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < saved.tagCount(); i++) {
            SavedPlace place = SavedPlace.read(saved.getCompoundTagAt(i));
            if (place != null) {
                here.add(place);
            }
        }
        if (!here.isEmpty()) {
            places.put(chunk, here);
        }
    }

    synchronized void save(Object chunk, NBTTagCompound data) {
        List<SavedPlace> here = places.get(chunk);
        if (here == null || here.isEmpty()) {
            return;
        }
        NBTTagList out = new NBTTagList();
        here.forEach(p -> out.appendTag(p.write()));
        data.setTag(TAG, out);
    }

    /** The place of a chunk with this name in this structure, or null. */
    @Nullable
    synchronized SavedPlace get(Object chunk, long placement, String name) {
        for (SavedPlace place : places.getOrDefault(chunk, Collections.<SavedPlace>emptyList())) {
            if (place.placement == placement && place.name.equals(name)) {
                return place;
            }
        }
        return null;
    }

    /** The places of a chunk that belong to a structure. */
    synchronized List<SavedPlace> of(Object chunk, Placement p) {
        List<SavedPlace> out = new ArrayList<>();
        for (SavedPlace place : places.getOrDefault(chunk, Collections.<SavedPlace>emptyList())) {
            if (place.belongsTo(p)) {
                out.add(place);
            }
        }
        return out;
    }

    /** All chunks with places, also objects the game has already let go. */
    synchronized void each(BiConsumer<Object, List<SavedPlace>> out) {
        places.forEach(out);
    }

    synchronized void clear() {
        places.clear();
    }
}
