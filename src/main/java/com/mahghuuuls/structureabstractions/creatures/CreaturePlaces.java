package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.definition.CreatureContents;
import com.mahghuuuls.structureabstractions.definition.CreaturePlace;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.BuildStamps;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * Lets the creatures of structures arrive. A place is saved with its chunk when its part of the
 * structure is written, and sleeps until the records say that the whole structure is complete.
 * Each place is looked at once a second; it works while a player who is not a spectator is within
 * its distance. Never loads land. What a place still owes is in its {@link PlaceState}, how a
 * creature is made in {@link CreatureMaker}, and where it can stand in {@link RoomFinder}. Server thread only, apart from the saving of chunks.
 */
public final class CreaturePlaces {

    /** Each place is looked at once in so many ticks. */
    private static final int INTERVAL = 20;
    /** Most creatures made in one tick on the whole server. */
    private static final int MOST_IN_A_TICK = 4;
    /** No further arrival begins in a tick after this many spots were looked at; a place that reaches far has up to 3267. */
    private static final int MOST_SPOTS_IN_A_TICK = 1000;
    /** The pause of a place whose creature could not be made or was refused, in ticks, at random between these. */
    private static final int LEAST_PAUSE = 200;
    private static final int MOST_PAUSE = 800;
    /** So many ticks the land must be loaded before a creature that is not there counts as gone. */
    private static final int SETTLED = 100;
    /** The pause of a place without room, in ticks. */
    private static final int ROOM_PAUSE = 40;
    /** The same after a search of more than {@link #MOST_SPOTS_IN_A_TICK} spots. A creature then still comes within 5 seconds when there is room again, unless more than about ten such places search. */
    private static final int LARGE_ROOM_PAUSE = 70;

    private final Function<ResourceLocation, StructureType> types;
    private final Function<World, PlacementLedger> ledgers;
    private final DiagnosticLog log;
    private final boolean on;
    private final CreatureMaker maker;
    private final ChunkPlaces places = new ChunkPlaces();
    private final CreatureWatch watch = new CreatureWatch(new Counter());
    private final Random random = new Random();
    /** Places that owe a creature now, served in turn. */
    private final Deque<Due> queue = new ArrayDeque<>();
    private long now;
    /** Spots that were looked at in this tick. */
    private int looked;
    /** The creature that is on its way now, or null; what joins the world meanwhile belongs to it. */
    @Nullable
    private Arrival arriving;
    /**
     * When another thread last saved a chunk, as after Ctrl+C on a dedicated server, or null. A
     * creature that came while its chunk was copied could be counted and yet be missing in the
     * copy, so nothing arrives for a while. The first chunk of such a save is not guarded: the
     * game tells of a chunk only after it has copied the creatures.
     */
    @Nullable
    private volatile Long savedElsewhere;

    private static final class Due {
        final Chunk chunk;
        final SavedPlace place;

        Due(Chunk chunk, SavedPlace place) {
            this.chunk = chunk;
            this.place = place;
        }
    }

    /** @param on whether anything arrives; what happens to creatures that already live is followed in any case */
    public CreaturePlaces(Function<ResourceLocation, StructureType> types, Function<World, PlacementLedger> ledgers, DiagnosticLog log, boolean on) {
        this.on = on;
        this.types = types;
        this.ledgers = ledgers;
        this.log = log;
        this.maker = new CreatureMaker(OldDragons.forLoadedMods(log::failure));
    }

    /** Saves the places of a part whose blocks were just written with the chunks they are in. */
    public void written(World world, Placement p, Template template, @Nullable Box columns) {
        for (CreaturePlace turned : template.view(p.libraryRotation()).creatures()) {
            SavedPlace place = SavedPlace.of(p, turned);
            if (columns == null || columns.contains(place.x, columns.minY(), place.z)) {
                Chunk chunk = world.getChunk(place.x >> 4, place.z >> 4);
                if (places.add(chunk, place)) {
                    chunk.markDirty();
                }
            }
        }
    }

    @SubscribeEvent
    public void onChunkDataLoad(ChunkDataEvent.Load event) {
        if (!event.getWorld().isRemote) {
            places.read(event.getChunk(), event.getData());
        }
    }

    @SubscribeEvent
    public void onChunkDataSave(ChunkDataEvent.Save event) {
        if (!event.getWorld().isRemote) {
            if (!event.getWorld().getMinecraftServer().isCallingFromMinecraftThread()) {
                savedElsewhere = System.nanoTime();
            }
            places.save(event.getChunk(), event.getData());
        }
    }

    /** Last, so that it only sees what no other mod refused. The watch hears of them too late: they are in a chunk then, like those that come with saved land. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(EntityJoinWorldEvent event) {
        // In a single player game this is also called on the thread of the client, for its own world.
        Arrival current = event.getWorld().isRemote ? null : arriving;
        if (current != null) {
            current.joined(event.getEntity());
        }
    }

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote) {
            watch.watch(event.getWorld());
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) {
            watch.forget(event.getWorld());
        }
    }

    /** Called at the end of each server tick. */
    public void tick() {
        now++;
        if (savingElsewhere()) {
            return;
        }
        if (now % INTERVAL == 0) {
            watch.look();
        }
        Map<World, List<EntityPlayer>> players = new IdentityHashMap<>();
        places.each((chunk, here) -> {
            Chunk c = (Chunk) chunk;
            if (Math.floorMod(c.x * 7 + c.z, INTERVAL) == now % INTERVAL && LoadedChunks.get(c.getWorld(), c.x, c.z) == c) {
                hearNews(c);
                for (SavedPlace place : here) {
                    missMissing(c, place);
                    CreatureContents.Place contents = place.queued ? null : contents(c, place, players);
                    if (contents != null) {
                        Due due = new Due(c, place);
                        if (place.state.next(new Menu(contents), random, INTERVAL) != PlaceState.NONE) {
                            place.queued = true;
                            queue.add(due);
                        }
                        saveNumbers(due);
                    }
                }
            }
        });
        looked = 0;
        for (int made = 0; made < MOST_IN_A_TICK && looked < MOST_SPOTS_IN_A_TICK && !queue.isEmpty() && !savingElsewhere();) {
            Due due = queue.remove();
            CreatureContents.Place contents = contents(due.chunk, due.place, players);
            due.place.queued = false;
            if (contents == null) {
                continue;
            }
            int creature = due.place.state.next(new Menu(contents), random, 0);
            saveNumbers(due);
            if (creature == PlaceState.NONE) {
                continue;
            }
            made++;
            if (arrive(due, contents, creature)) {
                due.place.queued = true;
                queue.add(due);
            }
        }
    }

    private boolean savingElsewhere() {
        Long saved = savedElsewhere;
        return saved != null && System.nanoTime() - saved < BuildStamps.SETTLED_NANOS;
    }

    /** What the place gives when it may work now, or null: it owes something, its chunk is loaded, a player is near and its structure is complete. */
    @Nullable
    private CreatureContents.Place contents(Chunk chunk, SavedPlace place, Map<World, List<EntityPlayer>> players) {
        if (!on || place.state.finished()) {
            return null;
        }
        World world = chunk.getWorld();
        List<EntityPlayer> near = players.computeIfAbsent(world, CreaturePlaces::watching);
        if (near.isEmpty() || now < place.notBefore || LoadedChunks.get(world, chunk.x, chunk.z) != chunk) {
            return null;
        }
        PlacementLedger ledger = ledgers.apply(world);
        Placement p = ledger == null ? null : ledger.get(place.placement);
        if (p == null || !p.completed() || !place.belongsTo(p) || CreatureBook.of(world).isStopped(place.structure())) {
            return null;
        }
        CreatureContents.Place contents = known(place, ledger);
        if (contents == null) {
            return null;
        }
        return isNear(place, contents, near) ? contents : null;
    }

    private static boolean isNear(SavedPlace place, CreatureContents.Place contents, List<EntityPlayer> players) {
        double reach = (double) contents.set().distance() * contents.set().distance();
        for (EntityPlayer player : players) {
            if (player.getDistanceSq(place.x + 0.5, place.y + 0.5, place.z + 0.5) <= reach) {
                return true;
            }
        }
        return false;
    }

    /** What the author gives the place now, or null when that is not known any more. */
    @Nullable
    private CreatureContents.Place known(SavedPlace place, @Nullable PlacementLedger ledger) {
        Placement p = ledger == null ? null : ledger.get(place.placement);
        StructureType type = types.apply(place.type);
        return p == null || !place.belongsTo(p) || type == null ? null : type.creatures().of(p.assembly(), p.template(), place.name);
    }

    private static List<EntityPlayer> watching(World world) {
        List<EntityPlayer> out = new ArrayList<>();
        for (EntityPlayer player : world.playerEntities) {
            if (!player.isSpectator()) {
                out.add(player);
            }
        }
        return out;
    }

    /** Lets one creature arrive; false when the place must wait. A failure costs only this place. */
    private boolean arrive(Due due, CreatureContents.Place contents, int index) {
        SavedPlace place = due.place;
        World world = due.chunk.getWorld();
        int group = place.state.group();
        CreatureContents.Creature what = contents.groups().get(group).creatures().get(index);
        if (world.getDifficulty() == EnumDifficulty.PEACEFUL && what.body().kinds().stream().anyMatch(CreaturePlaces::isMonster)) {
            place.waits = SavedPlace.Waits.PEACEFUL;
            return false;
        }
        VolumeSet space = ledgers.apply(world).get(place.placement).structureSpace();
        RoomFinder room = new RoomFinder(world, place, space, contents.set().spread());
        Arrival arrival = new Arrival(world, place);
        boolean fits = true;
        Throwable failure = null;
        arriving = arrival;
        try {
            fits = maker.make(arrival, place, what, group, index, room);
            if (fits) {
                arrival.join();
            }
        } catch (RuntimeException | LinkageError e) {
            failure = e;
        } finally {
            arriving = null;
        }
        looked += room.looked();
        // Also after a failure: another mod can throw when the creature is already in the world, and it must not come twice.
        try {
            arrival.settleUp();
        } catch (RuntimeException | LinkageError e) {
            failure = failure == null ? e : failure;
        }
        if (failure != null) {
            log.creatureFailed(place.placement, place.type, place.name, what.entry().id(), arrival.isThere(), failure);
        }
        if (!arrival.isThere()) {
            place.waits = fits ? SavedPlace.Waits.REFUSED : SavedPlace.Waits.NO_ROOM;
            place.notBefore = now + (fits ? LEAST_PAUSE + random.nextInt(MOST_PAUSE - LEAST_PAUSE + 1) : room.looked() > MOST_SPOTS_IN_A_TICK ? LARGE_ROOM_PAUSE : ROOM_PAUSE);
            return false;
        }
        EntityLiving creature = arrival.creature();
        place.waits = SavedPlace.Waits.NOTHING;
        place.state.count(index, creature.getUniqueID());
        saveNumbers(due);
        log.creatureArrived(place.placement, place.type, place.name, what.entry().id(), arrival.isWhole(), creature.posX, creature.posY, creature.posZ);
        return true;
    }

    /** Whether the game takes creatures of this kind away on Peaceful. */
    private static boolean isMonster(ResourceLocation id) {
        Class<?> kind = EntityList.getClass(id);
        return kind != null && IMob.class.isAssignableFrom(kind);
    }

    private static void saveNumbers(Due due) {
        if (due.place.state.takeChanged()) {
            due.chunk.markDirty();
        }
    }

    /** Keeps the numbers of the places right when something happens to their creatures. */
    private final class Counter implements CreatureWatch.News {

        @Override
        public void happened(EntityLiving creature, CreatureMark mark, CreatureBook.Event event) {
            // The one that is on its way is counted when all of it is there.
            if (arriving != null && arriving.creature() == creature) {
                return;
            }
            World world = creature.world;
            CreatureBook.News item = new CreatureBook.News(event, creature.getUniqueID(), mark);
            Chunk chunk = LoadedChunks.get(world, mark.chunkX, mark.chunkZ);
            if (chunk == null) {
                CreatureBook.of(world).keep(item);
            } else {
                hearNews(chunk);
                hear(chunk, item);
            }
        }

        @Override
        public void cameTwice(EntityLiving creature, CreatureMark mark) {
            log.creatureCameTwice(mark.placement, mark.place, creature.getName(), creature.posX, creature.posY, creature.posZ);
        }
    }

    /** Lets the places of a chunk hear what happened while it was not loaded. */
    private void hearNews(Chunk chunk) {
        for (CreatureBook.News item : CreatureBook.of(chunk.getWorld()).take(chunk.x, chunk.z)) {
            hear(chunk, item);
        }
    }

    private void hear(Chunk chunk, CreatureBook.News item) {
        SavedPlace place = places.get(chunk, item.mark.placement, item.mark.place);
        if (place == null) {
            return;
        }
        switch (item.event) {
        case GONE:
            place.state.gone(item.id);
            break;
        case TAKEN:
            place.state.taken(item.id, item.mark.number, item.mark.group, item.mark.creature);
            break;
        default:
            CreatureContents.Place contents = known(place, ledgers.apply(chunk.getWorld()));
            place.state.seen(contents == null ? null : new Menu(contents), random, item.id, item.mark.number, item.mark.group, item.mark.creature,
                    item.event == CreatureBook.Event.SEEN);
        }
        saveNumbers(new Due(chunk, place));
    }

    /** Stops counting creatures that are not there, although the land where they were last is loaded for a while: a crash took them. */
    private void missMissing(Chunk chunk, SavedPlace place) {
        World world = chunk.getWorld();
        for (UUID id : place.state.ids()) {
            ChunkPos last = watch.knows(world, id) ? null : CreatureBook.of(world).where(id);
            boolean missing = !watch.knows(world, id) && (last == null || LoadedChunks.get(world, last.x, last.z) != null);
            if (!missing) {
                place.missing.remove(id);
            } else if (now - place.missing.computeIfAbsent(id, i -> now) >= SETTLED) {
                place.missing.remove(id);
                CreatureBook.of(world).forget(id);
                place.state.gone(id);
                saveNumbers(new Due(chunk, place));
            }
        }
    }

    /** Lets nothing arrive any more in the places of a structure, also after a restart; false when they were stopped already. */
    public boolean stop(World world, Placement p) {
        return CreatureBook.of(world).stop(SavedPlace.structure(p));
    }

    /**
     * What each creature place of a structure did and does now, one line each. Loads no land.
     *
     * @param template the placement's template, or null when it is not known any more
     */
    public List<String> report(World world, Placement p, @Nullable Template template) {
        List<String> lines = new ArrayList<>();
        Set<String> told = new HashSet<>();
        Box all = p.structureSpace().bounds();
        List<EntityPlayer> players = watching(world);
        for (int x = all.minX() >> 4; x <= all.maxX() >> 4; x++) {
            for (int z = all.minZ() >> 4; z <= all.maxZ() >> 4; z++) {
                Chunk chunk = LoadedChunks.get(world, x, z);
                for (SavedPlace place : chunk == null ? Collections.<SavedPlace>emptyList() : places.of(chunk, p)) {
                    told.add(place.name);
                    lines.add(report(world, p, place, players));
                }
            }
        }
        for (CreaturePlace turned : template == null ? Collections.<CreaturePlace>emptyList() : template.view(p.libraryRotation()).creatures()) {
            if (told.add(turned.name())) {
                SavedPlace place = SavedPlace.of(p, turned);
                String why = LoadedChunks.get(world, place.x >> 4, place.z >> 4) == null ? "not loaded"
                        : p.completed() ? "nothing comes: the structure is older than this place" : "its part is not built yet";
                lines.add(where(place) + ": " + why);
            }
        }
        Collections.sort(lines);
        return lines;
    }

    private String report(World world, Placement p, SavedPlace place, List<EntityPlayer> players) {
        CreatureContents.Place contents = known(place, ledgers.apply(world));
        String numbers = " made, " + place.state.alive() + " alive, ";
        if (contents == null) {
            return where(place) + ": " + place.state.made() + numbers + "not known any more";
        }
        CreatureSet set = contents.set();
        Menu menu = new Menu(contents);
        String kind = set.returns() ? "returning, " : "once, ";
        int all = set.returns() ? set.total() : place.state.made() + place.state.outstanding(menu);
        // A place that works once has no total before it chose a group.
        String total = all == 0 ? "" : " of " + (set.returns() && all == CreatureSet.NO_END ? "no end" : String.valueOf(all));
        return where(place) + ": " + kind + place.state.made() + total + numbers + doing(world, p, place, menu, contents, players);
    }

    private String doing(World world, Placement p, SavedPlace place, Menu menu, CreatureContents.Place contents, List<EntityPlayer> players) {
        if (place.state.isDone(menu)) {
            return "done";
        }
        if (CreatureBook.of(world).isStopped(place.structure())) {
            return "stopped";
        }
        if (!on) {
            return "switched off";
        }
        if (!p.completed()) {
            return "waiting for its structure";
        }
        if (!PlaceState.givesAnything(menu)) {
            return "none of its creatures exists in this game";
        }
        if (!isNear(place, contents, players)) {
            return "waiting for a player";
        }
        if (menu.returns() && place.state.alive() >= menu.mostAlive()) {
            return "waiting until one is gone";
        }
        // The reason is about a creature that is still to come.
        switch (place.state.outstanding(menu) == 0 ? SavedPlace.Waits.NOTHING : place.waits) {
        case PEACEFUL:
            return "Peaceful";
        case NO_ROOM:
            return "no room";
        case REFUSED:
            return "refused";
        default:
            return "waiting for time";
        }
    }

    private static String where(SavedPlace place) {
        return "creature place " + place.name + " at " + place.x + " " + place.y + " " + place.z;
    }

    /** Must be called before the last save of a server that stops. */
    public void stopping() {
        watch.look();
    }

    /** Forgets everything between two server runs. */
    public void reset() {
        watch.clear();
        places.clear();
        queue.clear();
        now = 0;
        savedElsewhere = null;
    }

    /** What {@link PlaceState} may know of a place's contents. */
    private static final class Menu implements PlaceState.Menu {
        private static final int SECOND = 20;

        private final CreatureSet set;
        private final List<CreatureContents.Group> groups;

        Menu(CreatureContents.Place contents) {
            this.set = contents.set();
            this.groups = contents.groups();
        }

        @Override
        public boolean returns() {
            return set.returns();
        }

        @Override
        public int total() {
            return set.total();
        }

        @Override
        public int mostAlive() {
            return set.mostAlive();
        }

        @Override
        public int leastWait() {
            return set.leastWait() * SECOND;
        }

        @Override
        public int mostWait() {
            return set.mostWait() * SECOND;
        }

        @Override
        public int groups() {
            return groups.size();
        }

        @Override
        public int weight(int group) {
            return groups.get(group).usable() ? groups.get(group).weight() : 0;
        }

        @Override
        public int creatures(int group) {
            return groups.get(group).creatures().size();
        }

        @Override
        public boolean exists(int group, int creature) {
            return !groups.get(group).creatures().get(creature).missing();
        }

        @Override
        public int least(int group, int creature) {
            return groups.get(group).creatures().get(creature).entry().least();
        }

        @Override
        public int most(int group, int creature) {
            return groups.get(group).creatures().get(creature).entry().most();
        }
    }
}
