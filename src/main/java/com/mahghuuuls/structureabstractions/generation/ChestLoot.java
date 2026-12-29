package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.LootChests;
import com.mahghuuuls.structureabstractions.definition.LootRule;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.PendingHandoff;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityLockableLoot;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * Gives the chests of a complete structure the loot tables of its type's {@link LootRule}. The
 * structure is written with the contents of its template; when it is complete, a look comes first
 * that tells the chests in which somebody has put something, then the author's markers run, and
 * then every other chest is cleared and gets its table. Each chest is claimed in the ledger by a
 * name of its own before it is touched, so it gets its loot once, also across restarts. A chest in
 * a chunk that is not loaded waits in the ledger's queue. Server thread only.
 */
public final class ChestLoot {

    private final PlacedTemplates templates;
    private final ServerRunRules rules;
    private final DiagnosticLog log;
    /** What was found in the waiting chests of the chunks that loaded in this tick, by {@link #key}; none for a chest that may get its loot. */
    private final Map<World, Map<String, Look>> kept = new HashMap<>();

    public ChestLoot(PlacedTemplates templates, ServerRunRules rules, DiagnosticLog log) {
        this.rules = rules;
        this.templates = templates;
        this.log = log;
    }

    /** What a look into a chest found. */
    private enum Look {
        /** Only what its template put there, or nothing: it gets its loot. */
        OWN,
        /** Something that its template did not put there: it keeps what it has. */
        SOMEBODYS,
        /** It cannot be looked into, so what it has is not known and it keeps that. The error was logged. */
        FAILED
    }

    /** A chest of a placement that gets loot. */
    private static final class Chest {
        private final BlockPos at;
        private final ResourceLocation table;
        /** The loot table that the template gives it, or null. */
        @Nullable
        private final ResourceLocation templates;
        private Look look = Look.OWN;

        private Chest(BlockPos at, ResourceLocation table, @Nullable ResourceLocation templates) {
            this.at = at;
            this.table = table;
            this.templates = templates;
        }

        private String name() {
            return nameAt(at);
        }
    }

    private static String nameAt(BlockPos at) {
        return LootChests.RESERVED + " " + at.getX() + " " + at.getY() + " " + at.getZ();
    }

    /**
     * Whether the block at a marker has what the library or the marker's handler gave it when the
     * build completed in an earlier run: its content then does not speak against completing it again.
     */
    public static boolean wasFilled(Placement p, String marker, BlockPos at) {
        return p.markersHandedOff().contains(marker) || p.markersHandedOff().contains(nameAt(at));
    }

    /**
     * Whether the block at a marker is a chest that got, waits for or is about to get loot.
     *
     * @param rule what the type gives now, or null
     */
    public static boolean isLootChest(Placement p, String marker, BlockPos at, @Nullable LootRule rule) {
        return p.markersHandedOff().contains(nameAt(at)) || p.pendingHandoffs().stream().anyMatch(waiting -> waiting.marker().equals(nameAt(at)))
                || p.state() != PlacementState.COMPLETED && rule != null && rule.markers().contains(p.markerName(marker).name);
    }

    /** The loot chests of a placement in words; null when none of its chests has or waits for loot. */
    @Nullable
    public static String report(Placement p) {
        long settled = p.markersHandedOff().stream().filter(name -> name.startsWith(LootChests.RESERVED)).count();
        long waiting = p.pendingHandoffs().stream().filter(ChestLoot::isChest).count();
        return settled + waiting == 0 ? null : "loot chests: " + settled + " settled (each got loot, or keeps what it had), " + waiting + " waiting for their chunk to load";
    }

    /** Whether a waiting marker of the ledger is a chest that waits for its loot. */
    static boolean isChest(PendingHandoff waiting) {
        return waiting.marker().startsWith(LootChests.RESERVED) && waiting.placed() != null;
    }

    /**
     * Before the markers of a placement that was just completed run: queues its chests in chunks
     * that are not loaded, and looks into the others.
     *
     * @return what {@link #fill} needs when the markers have run
     */
    Runnable completed(World world, PlacementLedger ledger, Placement p, StructureType type, Template template) {
        List<Chest> loaded = new ArrayList<>();
        Set<Item> own = null;
        for (Chest chest : chests(p, rules.loot(world, type), template)) {
            if (p.markersHandedOff().contains(chest.name())) {
                continue;
            }
            Chunk chunk = LoadedChunks.get(world, chest.at.getX() >> 4, chest.at.getZ() >> 4);
            if (chunk == null) {
                ledger.queueHandoff(p, new Marker(chest.name(), chest.at.getX(), chest.at.getY(), chest.at.getZ(), 0));
                continue;
            }
            own = own == null ? LootChests.items(template) : own;
            chest.look = look(p, tile(chunk, chest.at), chest, own);
            loaded.add(chest);
        }
        return () -> {
            for (Chest chest : loaded) {
                if (ledger.claimMarker(p, chest.name())) {
                    fill(world, p, chest);
                }
            }
        };
    }

    /** A chunk with waiting chests of this placement loads: looks into them before anything else can change them. */
    void loaded(World world, Placement p, Chunk chunk) {
        Map<BlockPos, Chest> chests = null;
        Set<Item> own = null;
        for (PendingHandoff waiting : p.pendingHandoffs()) {
            if (waiting.chunkX() != chunk.x || waiting.chunkZ() != chunk.z || !isChest(waiting)) {
                continue;
            }
            if (chests == null) {
                Template template = templates.same(p);
                chests = waitingChests(world, p, template);
                own = template == null ? Collections.<Item>emptySet() : LootChests.items(template);
            }
            Chest chest = chests.get(at(waiting));
            Look look = chest == null ? Look.OWN : look(p, tile(chunk, chest.at), chest, own);
            Map<String, Look> here = kept.computeIfAbsent(world, w -> new HashMap<>());
            if (look == Look.OWN) {
                here.remove(key(p, waiting));
            } else {
                here.put(key(p, waiting), look);
            }
        }
    }

    /**
     * The waiting chests of a chunk that is loaded now, after its markers have run. Each is claimed
     * whatever happens then: one without a rule, or without the very template it was planned with,
     * keeps what it has for good.
     */
    void waited(World world, PlacementLedger ledger, Placement p, List<PendingHandoff> here) {
        Map<BlockPos, Chest> chests = null;
        int without = 0;
        for (PendingHandoff waiting : here) {
            if (!isChest(waiting)) {
                continue;
            }
            chests = chests == null ? waitingChests(world, p, templates.same(p)) : chests;
            Look look = kept.getOrDefault(world, Collections.<String, Look>emptyMap()).get(key(p, waiting));
            if (!ledger.claimQueuedMarker(p, waiting.marker())) {
                continue;
            }
            Chest chest = chests.get(at(waiting));
            if (chest != null) {
                chest.look = look == null ? Look.OWN : look;
                fill(world, p, chest);
            } else {
                without++;
            }
            kept.getOrDefault(world, new HashMap<>()).remove(key(p, waiting));
        }
        if (without > 0) {
            log.chestsWithoutLoot(p.id(), p.structureType(), without);
        }
    }

    private Map<BlockPos, Chest> waitingChests(World world, Placement p, @Nullable Template template) {
        StructureType type = templates.type(p);
        Map<BlockPos, Chest> byPlace = new HashMap<>();
        if (type != null && template != null) {
            chests(p, rules.loot(world, type), template).forEach(chest -> byPlace.put(chest.at, chest));
        }
        return byPlace;
    }

    /** The chests of a placement for which its type has a loot table, in world positions. */
    private static List<Chest> chests(Placement p, @Nullable LootRule rule, Template template) {
        if (rule == null) {
            return Collections.emptyList();
        }
        Map<BlockPos, Set<String>> markers = new HashMap<>();
        for (Marker m : MarkerHandoff.markersAt(template, p)) {
            markers.computeIfAbsent(new BlockPos(m.x(), m.y(), m.z()), at -> new HashSet<>()).add(p.markerName(m.name()).name);
        }
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        List<Chest> chests = new ArrayList<>();
        for (TemplateBlock block : LootChests.of(template)) {
            BlockPos at = new BlockPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
            ResourceLocation table = rule.table(markers.getOrDefault(at, Collections.<String>emptySet()));
            if (table != null) {
                chests.add(new Chest(at, table, LootChests.table(block)));
            }
        }
        return chests;
    }

    private Look look(Placement p, @Nullable TileEntity tile, Chest chest, Set<Item> own) {
        try {
            return isForeign(tile, chest, own) ? Look.SOMEBODYS : Look.OWN;
        } catch (RuntimeException | LinkageError e) {
            // A chest of another mod can fail in unexpected ways.
            log.chestFailed(p.id(), p.structureType(), where(chest), e);
            return Look.FAILED;
        }
    }

    private static String where(Chest chest) {
        return chest.at.getX() + " " + chest.at.getY() + " " + chest.at.getZ();
    }

    /**
     * Whether a chest holds something that its template did not put there: a loot table of somebody
     * else, or an item that no container of the template holds. A chest that a player or a hopper
     * emptied, wholly or in part, still counts as the template's.
     */
    private static boolean isForeign(@Nullable TileEntity tile, Chest chest, Set<Item> own) {
        if (!(tile instanceof TileEntityLockableLoot)) {
            return false;
        }
        TileEntityLockableLoot inventory = (TileEntityLockableLoot) tile;
        if (inventory.getLootTable() != null) {
            // To look into a slot would roll the loot. A crash can leave a chest with its new table and without its claim.
            return !inventory.getLootTable().equals(chest.templates) && !inventory.getLootTable().equals(chest.table);
        }
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty() && !own.contains(stack.getItem())) {
                return true;
            }
        }
        return false;
    }

    /** Clears a claimed chest and gives it its table; the game rolls the loot when somebody opens it. */
    private void fill(World world, Placement p, Chest chest) {
        String where = where(chest);
        if (chest.look != Look.OWN) {
            if (chest.look == Look.SOMEBODYS) {
                log.chestKept(p.id(), p.structureType(), where);
            }
            return;
        }
        Chunk chunk = LoadedChunks.get(world, chest.at.getX() >> 4, chest.at.getZ() >> 4);
        TileEntity tile = chunk == null ? null : tile(chunk, chest.at);
        if (!(tile instanceof TileEntityLockableLoot)) {
            // Somebody took the chest away.
            return;
        }
        TileEntityLockableLoot inventory = (TileEntityLockableLoot) tile;
        try {
            // Without its old table first, or clearing it would roll that loot.
            inventory.setLootTable(null, 0);
            inventory.clear();
            inventory.setLootTable(chest.table, new Random(world.getSeed() ^ chest.at.toLong() * 31 ^ p.id()).nextLong());
            inventory.markDirty();
            chunk.markDirty();
            log.chestFilled(p.id(), p.structureType(), where, chest.table);
        } catch (RuntimeException | LinkageError e) {
            // A chest of another mod can fail in unexpected ways.
            log.chestFailed(p.id(), p.structureType(), where, e);
        }
    }

    @Nullable
    private static TileEntity tile(Chunk chunk, BlockPos at) {
        return chunk.getTileEntity(at, Chunk.EnumCreateEntityType.CHECK);
    }

    private static BlockPos at(PendingHandoff waiting) {
        Marker placed = waiting.placed();
        return new BlockPos(placed.x(), placed.y(), placed.z());
    }

    private static String key(Placement p, PendingHandoff waiting) {
        return p.id() + " " + waiting.marker();
    }

    void forget(World world) {
        kept.remove(world);
    }

    void reset() {
        kept.clear();
    }
}
