package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants;

/**
 * What a dimension knows of creatures that are not with their place: in which chunk each was last,
 * and what happened to them while the place was not loaded; and the structures whose places an
 * operator stopped. Who belongs to a place is only in its {@link PlaceState}.
 * <p>
 * Locked, as the game may save it on another thread while the server stops.
 */
public final class CreatureBook extends WorldSavedData {

    /** The name of the file. Owned here. */
    private static final String NAME = "structureabstractions_creatures";

    /** What happened to a creature. */
    enum Event {
        /** It came into the world, alive. */
        SEEN,
        /** It came into the world as a corpse. */
        SEEN_DEAD,
        GONE,
        /** Peaceful removed it. */
        TAKEN
    }

    /** One thing that a place was not there to hear. */
    static final class News {
        final Event event;
        final UUID id;
        final CreatureMark mark;

        News(Event event, UUID id, CreatureMark mark) {
            this.event = event;
            this.id = id;
            this.mark = mark;
        }
    }

    /** By creature: the chunk it was last in, when that is not the one of its place. */
    private final Map<UUID, ChunkPos> away = new HashMap<>();
    /** By chunk of the place, in the order it happened. */
    private final Map<ChunkPos, List<News>> news = new HashMap<>();

    /** The structures whose places an operator stopped, each as its record says. */
    private final Set<String> stopped = new LinkedHashSet<>();

    /** Called by the game too. */
    public CreatureBook(String name) {
        super(name);
    }

    static CreatureBook of(World world) {
        MapStorage storage = world.getPerWorldStorage();
        CreatureBook book = (CreatureBook) storage.getOrLoadData(CreatureBook.class, NAME);
        if (book == null) {
            book = new CreatureBook(NAME);
            storage.setData(NAME, book);
        }
        return book;
    }

    /** Notes where a creature is. */
    synchronized void isAt(UUID id, CreatureMark mark, int chunkX, int chunkZ) {
        if (chunkX == mark.chunkX && chunkZ == mark.chunkZ) {
            forget(id);
            return;
        }
        ChunkPos before = away.get(id);
        if (before == null || before.x != chunkX || before.z != chunkZ) {
            away.put(id, new ChunkPos(chunkX, chunkZ));
            markDirty();
        }
    }

    synchronized void forget(UUID id) {
        if (away.remove(id) != null) {
            markDirty();
        }
    }

    /** The chunk a creature was last in, or null when that is the one of its place. */
    @Nullable
    synchronized ChunkPos where(UUID id) {
        return away.get(id);
    }

    private static boolean isOfTheDead(Event event) {
        return event == Event.GONE || event == Event.SEEN_DEAD;
    }

    /**
     * Keeps something for a place that is not loaded. The same again about a creature is not kept
     * twice, one that was gone and is there again was never gone, and a corpse that loads again and
     * again is one corpse. Only a corpse that never goes, beside a living double of it that comes and
     * goes, adds an entry each time.
     */
    synchronized void keep(News item) {
        List<News> here = news.computeIfAbsent(new ChunkPos(item.mark.chunkX, item.mark.chunkZ), c -> new ArrayList<>());
        for (int i = here.size() - 1; i >= 0; i--) {
            if (here.get(i).id.equals(item.id)) {
                if (here.get(i).event == item.event) {
                    return;
                }
                if (here.get(i).event == Event.GONE && item.event == Event.SEEN) {
                    here.remove(i);
                    markDirty();
                } else if (!isOfTheDead(here.get(i).event) || !isOfTheDead(item.event)) {
                    break;
                }
            }
        }
        here.add(item);
        markDirty();
    }

    /** What was kept for the places of a chunk; it is not kept any longer. */
    synchronized List<News> take(int chunkX, int chunkZ) {
        List<News> here = news.isEmpty() ? null : news.remove(new ChunkPos(chunkX, chunkZ));
        if (here == null) {
            return Collections.emptyList();
        }
        markDirty();
        return here;
    }

    /** Stops all places of a structure for good; false when they were stopped already. */
    synchronized boolean stop(String structure) {
        boolean first = stopped.add(structure);
        if (first) {
            markDirty();
        }
        return first;
    }

    synchronized boolean isStopped(String structure) {
        return !stopped.isEmpty() && stopped.contains(structure);
    }

    @Override
    public synchronized void readFromNBT(NBTTagCompound t) {
        away.clear();
        news.clear();
        stopped.clear();
        NBTTagList halted = t.getTagList("stopped", Constants.NBT.TAG_STRING);
        for (int i = 0; i < halted.tagCount(); i++) {
            stopped.add(halted.getStringTagAt(i));
        }
        NBTTagList places = t.getTagList("away", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < places.tagCount(); i++) {
            NBTTagCompound one = places.getCompoundTagAt(i);
            away.put(one.getUniqueId("id"), new ChunkPos(one.getInteger("x"), one.getInteger("z")));
        }
        NBTTagList kept = t.getTagList("news", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < kept.tagCount(); i++) {
            NBTTagCompound one = kept.getCompoundTagAt(i);
            int event = one.getByte("event");
            if (event >= 0 && event < Event.values().length) {
                CreatureMark mark = CreatureMark.read(one.getCompoundTag("mark"));
                news.computeIfAbsent(new ChunkPos(mark.chunkX, mark.chunkZ), c -> new ArrayList<>()).add(new News(Event.values()[event], one.getUniqueId("id"), mark));
            }
        }
    }

    @Override
    public synchronized NBTTagCompound writeToNBT(NBTTagCompound t) {
        NBTTagList places = new NBTTagList();
        away.forEach((id, chunk) -> {
            NBTTagCompound one = new NBTTagCompound();
            one.setUniqueId("id", id);
            one.setInteger("x", chunk.x);
            one.setInteger("z", chunk.z);
            places.appendTag(one);
        });
        t.setTag("away", places);
        NBTTagList kept = new NBTTagList();
        news.values().forEach(here -> here.forEach(item -> {
            NBTTagCompound one = new NBTTagCompound();
            one.setByte("event", (byte) item.event.ordinal());
            one.setUniqueId("id", item.id);
            one.setTag("mark", item.mark.write());
            kept.appendTag(one);
        }));
        t.setTag("news", kept);
        NBTTagList halted = new NBTTagList();
        stopped.forEach(s -> halted.appendTag(new NBTTagString(s)));
        t.setTag("stopped", halted);
        return t;
    }
}
