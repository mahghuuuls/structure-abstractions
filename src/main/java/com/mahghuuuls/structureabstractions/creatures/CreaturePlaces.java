package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import com.mahghuuuls.structureabstractions.definition.CreatureContents;
import com.mahghuuuls.structureabstractions.definition.CreaturePlace;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.BuildStamps;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * Lets the creatures of structures arrive. A place is saved with its chunk when its part of the
 * structure is written, and sleeps until the records say that the whole structure is complete.
 * Each place is looked at once a second; it works while a player who is not a spectator is within
 * its distance. Never loads land. What a place still owes is in its {@link PlaceState}, how a
 * creature is made in {@link CreatureMaker}. Server thread only, apart from the saving of chunks.
 */
public final class CreaturePlaces {

    /** Each place is looked at once in so many ticks. */
    private static final int INTERVAL = 20;
    /** Most creatures made in one tick on the whole server. */
    private static final int MOST_IN_A_TICK = 4;
    /** The pause of a place whose creature could not be made or was refused, in ticks, at random between these. */
    private static final int LEAST_PAUSE = 200;
    private static final int MOST_PAUSE = 800;

    private final Function<ResourceLocation, StructureType> types;
    private final Function<World, PlacementLedger> ledgers;
    private final DiagnosticLog log;
    private final CreatureMaker maker;
    private final ChunkPlaces places = new ChunkPlaces();
    private final Random random = new Random();
    /** Places that owe a creature now, served in turn. */
    private final Deque<Due> queue = new ArrayDeque<>();
    private long now;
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

    public CreaturePlaces(Function<ResourceLocation, StructureType> types, Function<World, PlacementLedger> ledgers, DiagnosticLog log) {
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

    /** Called at the end of each server tick. */
    public void tick() {
        now++;
        if (savingElsewhere()) {
            return;
        }
        Map<World, List<EntityPlayer>> players = new IdentityHashMap<>();
        places.each((chunk, here) -> {
            Chunk c = (Chunk) chunk;
            if (Math.floorMod(c.x * 7 + c.z, INTERVAL) == now % INTERVAL) {
                for (SavedPlace place : here) {
                    if (!place.queued && contents(c, place, players) != null) {
                        place.queued = true;
                        queue.add(new Due(c, place));
                    }
                }
            }
        });
        for (int made = 0; made < MOST_IN_A_TICK && !queue.isEmpty() && !savingElsewhere();) {
            Due due = queue.remove();
            CreatureContents.Place contents = contents(due.chunk, due.place, players);
            due.place.queued = false;
            if (contents == null) {
                continue;
            }
            Menu menu = new Menu(contents);
            int creature = due.place.state.next(menu, random);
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
        if (place.state.finished()) {
            return null;
        }
        World world = chunk.getWorld();
        List<EntityPlayer> near = players.computeIfAbsent(world, CreaturePlaces::watching);
        if (near.isEmpty() || now < place.notBefore || LoadedChunks.get(world, chunk.x, chunk.z) != chunk) {
            return null;
        }
        PlacementLedger ledger = ledgers.apply(world);
        Placement p = ledger == null ? null : ledger.get(place.placement);
        if (p == null || !p.completed() || !place.belongsTo(p)) {
            return null;
        }
        StructureType type = types.apply(place.type);
        CreatureContents.Place contents = type == null ? null : type.creatures().of(p.assembly(), p.template(), place.name);
        if (contents == null) {
            return null;
        }
        double reach = (double) contents.set().distance() * contents.set().distance();
        for (EntityPlayer player : near) {
            if (player.getDistanceSq(place.x + 0.5, place.y + 0.5, place.z + 0.5) <= reach) {
                return contents;
            }
        }
        return null;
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
        EntityLiving creature = null;
        Throwable failure = null;
        try {
            creature = maker.make(world, place, what, group, index, place.state.made(), e -> fits(world, e));
            if (creature == null) {
                return false;
            }
            world.spawnEntity(creature);
        } catch (RuntimeException | LinkageError e) {
            failure = e;
        }
        // Also after a failure: another mod can throw when the creature is already in the world, and it must not come twice.
        boolean there = creature != null && creature.addedToChunk;
        if (failure != null) {
            log.creatureFailed(place.placement, place.type, place.name, what.entry().id(), there, failure);
        }
        if (!there) {
            place.notBefore = now + LEAST_PAUSE + random.nextInt(MOST_PAUSE - LEAST_PAUSE + 1);
            return false;
        }
        place.state.count(index);
        saveNumbers(due);
        log.creatureArrived(place.placement, place.type, place.name, what.entry().id(), creature.posX, creature.posY, creature.posZ);
        return true;
    }

    private static void saveNumbers(Due due) {
        if (due.place.state.takeChanged()) {
            due.chunk.markDirty();
        }
    }

    /** Whether no block is in the creature's way. Looks only at loaded land. */
    private static boolean fits(World world, EntityLiving creature) {
        AxisAlignedBB box = creature.getEntityBoundingBox();
        for (int x = MathHelper.floor(box.minX) - 1 >> 4; x <= MathHelper.floor(box.maxX) + 1 >> 4; x++) {
            for (int z = MathHelper.floor(box.minZ) - 1 >> 4; z <= MathHelper.floor(box.maxZ) + 1 >> 4; z++) {
                if (LoadedChunks.get(world, x, z) == null) {
                    return false;
                }
            }
        }
        return world.getCollisionBoxes(creature, box).isEmpty();
    }

    /** Forgets everything between two server runs. */
    public void reset() {
        places.clear();
        queue.clear();
        now = 0;
        savedElsewhere = null;
    }

    /** What {@link PlaceState} may know of a place's contents. */
    private static final class Menu implements PlaceState.Menu {
        private final List<CreatureContents.Group> groups;

        Menu(CreatureContents.Place contents) {
            this.groups = contents.groups();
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
