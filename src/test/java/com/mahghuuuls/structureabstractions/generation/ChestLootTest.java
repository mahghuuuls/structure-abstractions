package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.LootRule;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateFiles;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** The loot that a structure file gives to the chests of its structures. */
class ChestLootTest {

    private static final ResourceLocation TOWER = new ResourceLocation("pack:tower");
    private static final String ALL = "minecraft:chests/simple_dungeon";
    private static final String BOSS = "minecraft:chests/end_city_treasure";
    private static final String BOTH = "{\"all\": \"" + ALL + "\", \"markers\": {\"boss\": \"" + BOSS + "\"}}";
    private static final String MARKERS = "{\"format\": 2, \"markers\": [{\"name\": \"boss\", \"pos\": [1,1,1]}, {\"name\": \"door\", \"pos\": [2,1,0]}]}";

    @TempDir
    Path folder;

    private final BlockFiles game = new BlockFiles();
    private final List<String> warnings = new ArrayList<>();
    private final SmallWorld world = new SmallWorld();
    /** What the last tower was built from. */
    private Template template;
    private long nextId = 1;
    /** Moves the next towers this far from the edge of a chunk. */
    private int shift;
    private final PlacementLedger ledger = new PlacementLedger(0, new PlacementLedger.IdSource() {
        @Override
        public long next() {
            return nextId++;
        }

        @Override
        public void keepAbove(long usedId) {
        }
    }, () -> { });

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Three chests: one at the marker boss, one with diamonds, one with a loot table of the template's own. */
    private void tower(String sidecar) throws IOException {
        building(sidecar, "1,1,1 chest", "3,1,3 chest {Items:[{Slot:0b,id:\"minecraft:diamond\",Count:5b,Damage:0s},{Slot:1b,id:\"minecraft:diamond\",Count:1b,Damage:0s}]}",
                "3,1,1 chest {LootTable:\"minecraft:chests/igloo_chest\"}");
    }

    private void building(String sidecar, String... blocks) throws IOException {
        game.put(TOWER.toString(), 5, 6, 5, sidecar, blocks);
        for (String ending : new String[] {TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR}) {
            try (InputStream in = game.open(TOWER, ending)) {
                Path file = folder.resolve("pack/tower" + ending);
                Files.createDirectories(file.getParent());
                Files.deleteIfExists(file);
                Files.copy(in, file);
            }
        }
    }

    private DefinitionRegistry start(String loot) throws IOException {
        return start(loot, "");
    }

    private DefinitionRegistry start(String loot, String more) throws IOException {
        Files.createDirectories(folder.resolve("pack"));
        Files.write(folder.resolve("pack/tower.structure.json"),
                ("{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5" + (loot == null ? "" : ", \"loot\": " + loot) + more + "}").getBytes(StandardCharsets.UTF_8));
        return load(null);
    }

    /** @param mod the type as a mod registers it, or null when only files do */
    private DefinitionRegistry load(@Nullable StructureTypeSpec mod) {
        warnings.clear();
        DefinitionRegistry registry = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message) {
                warnings.add("ERROR " + message);
            }
        });
        if (mod != null) {
            registry.register(TOWER, mod);
        }
        registry.closeAndLoad(game, game, new PackTemplates(folder.toFile()));
        return registry;
    }

    private List<String> problems(String loot) throws IOException {
        return start(loot).get(TOWER).disabledReasons();
    }

    private DiagnosticLog log() {
        return new DiagnosticLog(new DiagnosticLog.Sink() {
            @Override
            public void info(String message) {
                if (message.contains("chest(s)")) {
                    warnings.add("INFO " + message);
                }
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message, Throwable cause) {
                warnings.add("ERROR " + message);
            }
        }, false);
    }

    /** What a server run has: the types, and the chests that wait. */
    private final class Run {
        final DefinitionRegistry registry;
        final MarkerHandoff handoff;
        final ChestLoot chests;
        final ServerRunRules rules;

        Run(DefinitionRegistry registry) {
            this.registry = registry;
            PlacedTemplates placed = new PlacedTemplates(registry);
            rules = new ServerRunRules(registry, null, warnings::add);
            rules.check(table -> !table.toString().contains("gone"));
            chests = new ChestLoot(placed, rules, log());
            handoff = new MarkerHandoff(placed, chests, new GenerationStats(), log());
        }

        void complete(Placement p) {
            StructureType type = registry.get(TOWER);
            handoff.completed(world, ledger, p, type, type.templates().get(0));
        }

        /** The chunk of a chest loads. */
        void load(Placement p, BlockPos chest) {
            world.missing.clear();
            chests.loaded(world, p, world.getChunk(chest));
            handoff.handOffQueued(world, ledger, p, chest.getX() >> 4, chest.getZ() >> 4);
        }
    }

    /** A complete tower in the world, its chests as the template has them. */
    private Placement stand(DefinitionRegistry registry, Rotation rotation) {
        template = registry.get(TOWER).templates().get(0);
        int x = 160 * (int) nextId + shift;
        Candidate c = new Candidate(TOWER, TOWER, 0, x, 60, 0, rotation, VolumeSet.of(Box.ofSize(x, 60, 0, 5, 6, 5)), VolumeSet.empty(), new ArrayList<Box>(),
                VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED);
        Placement p = ledger.reserve(c.withAssembly(template.assembly()).withBuildRecord(VolumeSet.empty(), template.identity())).placement();
        for (TemplateBlock block : template.blocks()) {
            if (block.tileData() != null) {
                BlockPos at = at(p, block.x(), block.y(), block.z());
                world.setBlockState(at, Blocks.CHEST.getDefaultState(), 2);
                world.setTileEntity(at, TileEntity.create(world, block.tileData()));
            }
        }
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, null);
        ledger.setState(p, PlacementState.COMPLETED, null);
        return p;
    }

    private BlockPos at(Placement p, int x, int y, int z) {
        TemplateTransform t = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        return new BlockPos(t.worldX(x, z), t.worldY(y), t.worldZ(x, z));
    }

    private TileEntityChest chest(BlockPos at) {
        return (TileEntityChest) world.getTileEntity(at);
    }

    private String table(BlockPos at) {
        return String.valueOf(chest(at).getLootTable());
    }

    /** The items of a chest without a loot table. */
    private List<Item> items(BlockPos at) {
        assertNull(chest(at).getLootTable());
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < 27; i++) {
            if (!chest(at).getStackInSlot(i).isEmpty()) {
                items.add(chest(at).getStackInSlot(i).getItem());
            }
        }
        return items;
    }

    private static long seed(TileEntityChest chest) {
        return chest.writeToNBT(new net.minecraft.nbt.NBTTagCompound()).getLong("LootTableSeed");
    }

    @Test
    void theMarkerNameWinsOverAllInEveryTurnAndTheTemplatesContentGoes() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        assertTrue(registry.get(TOWER).enabled(), warnings.toString());
        Run run = new Run(registry);
        for (Rotation rotation : Rotation.values()) {
            Placement p = stand(registry, rotation);
            run.complete(p);
            assertEquals(BOSS, table(at(p, 1, 1, 1)), rotation.toString());
            assertEquals(ALL, table(at(p, 3, 1, 3)), rotation.toString());
            assertEquals(ALL, table(at(p, 3, 1, 1)), rotation.toString());
            chest(at(p, 3, 1, 3)).setLootTable(null, 0);
            assertTrue(items(at(p, 3, 1, 3)).isEmpty(), "the diamonds of the template are gone");
            assertNotEquals(seed(chest(at(p, 1, 1, 1))), seed(chest(at(p, 3, 1, 1))));
        }
    }

    @Test
    void lootForAMarkerAloneLeavesTheOthers() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start("{\"markers\": {\"boss\": \"" + BOSS + "\"}}");
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)));
        assertEquals("[" + Items.DIAMOND + ", " + Items.DIAMOND + "]", items(at(p, 3, 1, 3)).toString());
        assertEquals("minecraft:chests/igloo_chest", table(at(p, 3, 1, 1)));
    }

    @Test
    void aChestGetsItsLootOnce() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        BlockPos boss = at(p, 1, 1, 1);
        chest(boss).setLootTable(null, 0);
        // After a restart, a player who emptied it finds it empty.
        new Run(start(BOTH)).complete(p);
        assertTrue(items(boss).isEmpty());
        assertEquals(3, p.markersHandedOff().size(), p.markersHandedOff().toString());
        assertTrue(p.pendingHandoffs().isEmpty());
    }

    @Test
    void whatSomebodyPutInStays() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        BlockPos boss = at(p, 1, 1, 1);
        BlockPos diamonds = at(p, 3, 1, 3);
        BlockPos own = at(p, 3, 1, 1);
        chest(boss).setInventorySlotContents(4, new ItemStack(Items.STICK));
        chest(diamonds).setInventorySlotContents(0, ItemStack.EMPTY);
        chest(own).setLootTable(new ResourceLocation("other:table"), 0);
        warnings.clear();
        new Run(registry).complete(p);
        assertEquals("[" + Items.STICK + "]", items(boss).toString());
        assertEquals(ALL, table(diamonds), "taking something out does not make it somebody's");
        assertEquals("other:table", table(own));
        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains(boss.getX() + " " + boss.getY() + " " + boss.getZ()) && warnings.get(0).contains("keeps what is in it"), warnings.get(0));
    }

    @Test
    void aChestInLandThatIsNotLoadedWaitsAlsoAcrossARestart() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        BlockPos boss = at(p, 1, 1, 1);
        BlockPos diamonds = at(p, 3, 1, 3);
        world.missing.add((boss.getX() >> 4) + " " + (boss.getZ() >> 4));
        Run first = new Run(registry);
        first.complete(p);
        first.complete(p);
        assertEquals(3, p.pendingHandoffs().size(), "each once");
        world.missing.clear();
        assertEquals("[]", items(boss).toString());

        Run second = new Run(start(BOTH));
        chest(diamonds).setInventorySlotContents(9, new ItemStack(Items.STICK));
        warnings.clear();
        second.load(p, boss);
        assertEquals(BOSS, table(boss));
        assertEquals(3, items(diamonds).size(), "somebody put a stick beside the diamonds");
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(p.pendingHandoffs().isEmpty());
        chest(boss).setLootTable(null, 0);
        second.load(p, boss);
        assertTrue(items(boss).isEmpty(), "never twice");
    }

    @Test
    void aChestThatHasItsTableButNoClaimAfterACrashIsNotSomebodys() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        chest(at(p, 1, 1, 1)).setLootTable(new ResourceLocation(BOSS), 1);
        chest(at(p, 3, 1, 3)).setLootTable(new ResourceLocation(BOSS), 1);
        warnings.clear();
        new Run(registry).complete(p);
        assertEquals(1, warnings.size(), "only the chest with the table of another chest: " + warnings);
        assertEquals(BOSS, table(at(p, 1, 1, 1)));
        assertEquals(3, p.markersHandedOff().stream().filter(name -> name.startsWith("structureabstractions:chest")).count());
    }

    @Test
    void aMarkerIsCalledALootChestFromThePlanToTheEnd() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        BlockPos boss = at(p, 1, 1, 1);
        BlockPos door = at(p, 2, 1, 0);
        Run run = new Run(registry);
        LootRule rule = run.rules.loot(world, registry.get(TOWER));
        assertFalse(ChestLoot.isLootChest(p, "boss", boss, rule), "it was complete before its type had loot");
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, null);
        assertTrue(ChestLoot.isLootChest(p, "boss", boss, rule));
        assertFalse(ChestLoot.isLootChest(p, "door", door, rule));
        assertFalse(ChestLoot.isLootChest(p, "boss", boss, null));
        ledger.setState(p, PlacementState.COMPLETED, null);
        world.missing.add((boss.getX() >> 4) + " " + (boss.getZ() >> 4));
        run.complete(p);
        assertEquals("loot chests: 0 settled (each got loot, or keeps what it had), 3 waiting for their chunk to load", ChestLoot.report(p));
        assertTrue(ChestLoot.isLootChest(p, "boss", boss, null), "it waits");
        run.load(p, boss);
        assertTrue(ChestLoot.isLootChest(p, "boss", boss, null), "it is done");
        assertFalse(ChestLoot.isLootChest(p, "door", door, rule));
    }

    @Test
    void aMarkerThatItsHandlerFilledDoesNotStopARetry() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = mod();
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertTrue(ChestLoot.wasFilled(p, "boss", at(p, 1, 1, 1)));
        assertFalse(ChestLoot.wasFilled(p, "door", at(p, 2, 1, 0)));
    }

    @Test
    void theMarkersOfLandThatLoadsLaterRunBeforeItsChestsGetTheirLoot() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        DefinitionRegistry registry = mod();
        Placement p = stand(registry, Rotation.NONE);
        BlockPos boss = at(p, 1, 1, 1);
        world.missing.add((boss.getX() >> 4) + " " + (boss.getZ() >> 4));
        Run run = new Run(registry);
        run.complete(p);
        assertEquals(0, handled);
        run.load(p, boss);
        assertEquals(1, handled);
        assertEquals(ALL, table(boss), "the stick of the mod is gone");
    }

    @Test
    void aWaitingChestWithoutItsRuleKeepsWhatItHasForGood() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        BlockPos diamonds = at(p, 3, 1, 3);
        world.missing.add((diamonds.getX() >> 4) + " " + (diamonds.getZ() >> 4));
        new Run(registry).complete(p);
        new Run(start(null)).load(p, diamonds);
        assertEquals(2, items(diamonds).size());
        assertTrue(p.pendingHandoffs().isEmpty());
        new Run(start(BOTH)).load(p, diamonds);
        assertEquals(2, items(diamonds).size(), "the chest was there for a player already");
    }

    @Test
    void aChestThatSomebodyTookAwayIsNoProblem() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        world.removeTileEntity(at(p, 1, 1, 1));
        world.setBlockState(at(p, 1, 1, 1), Blocks.STONE.getDefaultState(), 2);
        warnings.clear();
        new Run(registry).complete(p);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(ALL, table(at(p, 3, 1, 3)));
    }

    /** A chest of another mod that needs its world to look into it, also when it has none. */
    public static class NeedsItsWorld extends TileEntityChest {
        static boolean broken;

        @Override
        public ItemStack getStackInSlot(int index) {
            if (broken) {
                throw new NoClassDefFoundError("a class of another mod");
            }
            return super.getStackInSlot(index);
        }
    }

    /** A chest in which a mod changes diamonds into emeralds while it is loaded. */
    public static class Changes extends TileEntityChest {
        @Override
        public void readFromNBT(net.minecraft.nbt.NBTTagCompound data) {
            super.readFromNBT(data);
            setInventorySlotContents(0, new ItemStack(Items.EMERALD));
        }
    }

    @Test
    void aRetryAfterACrashDoesNotStopAtTheLootOfTheFirstTime() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        for (boolean first : new boolean[] {false, true}) {
            Placement p = stand(registry, Rotation.NONE);
            Run run = new Run(registry);
            if (first) {
                run.complete(p);
                assertEquals(BOSS, table(at(p, 1, 1, 1)));
                assertEquals("loot chests: 3 settled (each got loot, or keeps what it had), 0 waiting for their chunk to load", ChestLoot.report(p));
            } else {
                // The same content in the same chest, but not from the library.
                chest(at(p, 1, 1, 1)).setLootTable(new ResourceLocation(BOSS), 1);
                assertNull(ChestLoot.report(p));
            }
            assertEquals(first, ChestLoot.wasFilled(p, "boss", at(p, 1, 1, 1)));
            assertFalse(ChestLoot.wasFilled(p, "door", at(p, 2, 1, 0)));
            ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, null);
            new PartBuilder(null, new GenerationStats(), log(), null, run.handoff, new com.mahghuuuls.structureabstractions.ledger.BuildStamps(), new PlacementBuilder.Listener() {
                @Override
                public void written(net.minecraft.world.World w, Placement q, Template t, Box part) {
                }

                @Override
                public void completed(net.minecraft.world.World w, PlacementLedger l, Placement q) {
                }
            }, null).complete(world, ledger, p, registry.get(TOWER), template);
            assertEquals(first ? PlacementState.COMPLETED : PlacementState.SUSPENDED, p.state(), warnings.toString());
        }
    }

    @Test
    void aRetryOfABuildInOneStepDoesNotStopAtTheLootOfTheFirstTime() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        StructureType type = registry.get(TOWER);
        for (Boolean first : new Boolean[] {false, true, null}) {
            Placement p = stand(registry, Rotation.NONE);
            for (TemplateBlock block : template.blocks()) {
                if (block.tileData() == null && !block.air()) {
                    world.setBlockState(at(p, block.x(), block.y(), block.z()), block.state(), 2);
                }
            }
            Run run = new Run(registry);
            if (first == Boolean.TRUE) {
                run.complete(p);
            } else if (first == Boolean.FALSE) {
                chest(at(p, 1, 1, 1)).setLootTable(new ResourceLocation(BOSS), 1);
            }
            PlacementBuilder builder = new PlacementBuilder(new GenerationStats(), log(), () -> false, new com.mahghuuuls.structureabstractions.ledger.BuildStamps(), run.chests,
                    new PlacementBuilder.Listener() {
                @Override
                public void written(net.minecraft.world.World w, Placement q, Template t, Box part) {
                }

                @Override
                public void completed(net.minecraft.world.World w, PlacementLedger l, Placement q) {
                }
            });
            // As a check leaves it that stopped the build after every block was written.
            ledger.setProgress(p, "BEFORE_CHECKS", 0xcbf29ce484222325L);
            ledger.setState(p, PlacementState.SUSPENDED, "unresolved");
            builder.recover(world, ledger, p, type, new PlacedTemplates(registry).find(p));
            assertEquals(first == Boolean.FALSE ? PlacementState.SUSPENDED : PlacementState.COMPLETED, p.state(), p.stateReason() + warnings);
            assertEquals(first == Boolean.FALSE ? "content before completion" : "", p.stateReason());
            if (first == null) {
                assertEquals(ALL, table(at(p, 3, 1, 3)), "a build that was not complete before gets its loot now");
            }
        }
    }

    @Test
    void aChestOfAnotherModThatCannotBeLookedIntoHurtsNothing() throws IOException {
        TileEntity.register("test:needs_world", NeedsItsWorld.class);
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        for (boolean waits : new boolean[] {false, true}) {
            Placement p = stand(registry, Rotation.NONE);
            BlockPos bad = at(p, 3, 1, 3);
            NeedsItsWorld.broken = false;
            NeedsItsWorld chest = new NeedsItsWorld();
            chest.setInventorySlotContents(0, new ItemStack(Items.DIAMOND));
            world.setTileEntity(bad, chest);
            Run run = new Run(registry);
            warnings.clear();
            try {
                NeedsItsWorld.broken = true;
                if (waits) {
                    world.missing.add((bad.getX() >> 4) + " " + (bad.getZ() >> 4));
                }
                run.complete(p);
                if (waits) {
                    run.load(p, bad);
                }
            } finally {
                NeedsItsWorld.broken = false;
                world.missing.clear();
            }
            assertEquals(1, warnings.stream().filter(line -> line.startsWith("ERROR Generation failure: the chest at " + bad.getX() + " ")).count(), warnings.toString());
            assertEquals(1, warnings.size(), "and nothing is said about somebody: " + warnings);
            assertEquals("[" + Items.DIAMOND + "]", items(bad).toString(), "what is in it is not known, so it stays");
            assertEquals(BOSS, table(at(p, 1, 1, 1)), "the others get theirs");
        }
    }

    @Test
    void aContainerOfTheTemplateThatCannotBeLookedIntoIsLeftOut() throws IOException {
        TileEntity.register("test:needs_world", NeedsItsWorld.class);
        building(MARKERS, "1,1,1 chest", "3,1,1 chest {id:\"test:needs_world\",Items:[{Slot:0b,id:\"minecraft:diamond\",Count:5b,Damage:0s}]}",
                "3,1,3 chest {Items:[{Slot:0b,id:\"minecraft:emerald\",Count:5b,Damage:0s}]}");
        Template read = start(BOTH).get(TOWER).templates().get(0);
        try {
            NeedsItsWorld.broken = true;
            assertEquals("[" + Items.EMERALD + "]", com.mahghuuuls.structureabstractions.definition.LootChests.items(read).toString());
        } finally {
            NeedsItsWorld.broken = false;
        }
    }

    @Test
    void anItemIsTheTemplatesWithDamageWithDataAndAsAModChangesIt() throws IOException {
        TileEntity.register("test:changes", Changes.class);
        building(MARKERS, "1,1,1 chest", "3,1,1 chest {id:\"test:changes\",Items:[{Slot:0b,id:\"minecraft:diamond\",Count:5b,Damage:0s}]}",
                "3,1,3 chest {Items:[{Slot:0b,id:\"minecraft:iron_sword\",Count:1b,Damage:37s,tag:{display:{Name:\"Old\"}}}]}");
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        assertEquals("[" + Items.EMERALD + "]", items(at(p, 3, 1, 1)).toString());
        // Used a little before the structure was complete.
        chest(at(p, 3, 1, 3)).getStackInSlot(0).setItemDamage(50);
        warnings.clear();
        new Run(registry).complete(p);
        assertEquals(ALL, table(at(p, 3, 1, 1)));
        assertEquals(ALL, table(at(p, 3, 1, 3)));
        assertEquals("[]", warnings.toString());
    }

    @Test
    void aWaitingChestOfAChangedTemplateKeepsWhatItHas() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        BlockPos diamonds = at(p, 3, 1, 3);
        world.missing.add((diamonds.getX() >> 4) + " " + (diamonds.getZ() >> 4));
        new Run(registry).complete(p);
        building(MARKERS, "1,1,1 chest", "3,1,3 chest {Items:[{Slot:0b,id:\"minecraft:iron_ingot\",Count:5b,Damage:0s}]}");
        Run second = new Run(start(BOTH));
        warnings.clear();
        second.load(p, diamonds);
        assertEquals("[" + Items.DIAMOND + ", " + Items.DIAMOND + "]", items(diamonds).toString());
        assertEquals(1, warnings.size(), "nobody is blamed: " + warnings);
        assertTrue(warnings.get(0).contains("INFO 3 chest(s) of placement #" + p.id()), warnings.get(0));
        assertTrue(p.pendingHandoffs().isEmpty(), "and it is not asked again");
    }

    @Test
    void aMarkerWithLootIsNotSaidToDoNothing() throws IOException {
        tower(MARKERS);
        start(BOTH);
        assertFalse(warnings.stream().anyMatch(w -> w.contains("marker boss")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("marker door")), warnings.toString());
        start("{\"all\": \"" + ALL + "\"}");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("marker boss")), warnings.toString());
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        start(BOTH);
        assertFalse(warnings.stream().anyMatch(w -> w.contains("marker boss")), "the change takes its place, but the file is right: " + warnings);
    }

    @Test
    void aRuleThatNoChestCanFollowTurnsTheTypeOff() throws IOException {
        tower(MARKERS);
        assertEquals("[\"loot\" names the marker \"bos\", which no template of the structure has; their markers are boss, door]",
                problems("{\"markers\": {\"bos\": \"" + BOSS + "\"}}").toString());
        assertEquals("[\"loot\" names the marker \"door\", but template pack:tower has no block that can hold loot at it, at 2 1 0]",
                problems("{\"all\": \"" + ALL + "\", \"markers\": {\"door\": \"" + BOSS + "\"}}").toString());
        building(MARKERS);
        assertEquals("[\"loot\" gives loot to all chests, but no template of the structure has a block that can hold loot]", problems("{\"all\": \"" + ALL + "\"}").toString());
    }

    @Test
    void aWrongFormIsNamed() throws IOException {
        tower(MARKERS);
        for (String[] one : new String[][] {{"{}", "it is {}"}, {"{\"markers\": {}}", "it is {\"markers\":{}}"}, {"\"" + ALL + "\"", "must be an object such as"}, {"{\"every\": \"" + ALL + "\"}", "it has no part \"every\""},
                {"{\"all\": 5}", "the loot table of \"all\" is 5"}, {"{\"all\": \"Big Chest\"}", "the loot table of \"all\" is \"Big Chest\""},
                {"{\"markers\": [\"boss\"]}", "its part \"markers\" must be an object"}, {"{\"markers\": {\"boss\": \"\"}}", "the loot table of marker \"boss\" is \"\""}}) {
            List<String> problems = problems(one[0]);
            assertEquals(1, problems.size(), one[0] + " " + problems);
            assertTrue(problems.get(0).startsWith("\"loot\" must be") && problems.get(0).contains(one[1]), problems.get(0));
        }
        List<String> all = problems("{\"all\": 5, \"every\": 1, \"markers\": {\"boss\": 6, \"door\": \"Big Chest\"}}");
        assertEquals(4, all.size(), "every wrong part is named: " + all);
    }

    @Test
    void theNamesOfTheLibraryAreNotForMarkers() throws IOException {
        tower(MARKERS.replace("boss", "structureabstractions:chest 1 2 3"));
        List<String> problems = problems(null);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("kept for the library"), problems.get(0));
    }

    /** Rules that looked into a world with these tables only. */
    private ServerRunRules rules(DefinitionRegistry registry, String... tables) {
        warnings.clear();
        ServerRunRules rules = new ServerRunRules(registry, null, warnings::add);
        rules.check(table -> java.util.Arrays.asList(tables).contains(table.toString()));
        return rules;
    }

    @Test
    void lootThatDoesNotExistHoldsTheTypeBackInThatWorldOnly() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        StructureType type = registry.get(TOWER);
        warnings.clear();
        ServerRunRules rules = new ServerRunRules(registry, null, warnings::add);
        RequestService api = new RequestService(registry, null, rules, null, null);
        assertTrue(api.typeStatus(TOWER).state() == com.mahghuuuls.structureabstractions.api.TypeStatus.State.ENABLED, "before a world is there, what the registry says");
        assertTrue(api.typeStatus(TOWER).largestSize() > 0 && !api.templateMarkers(TOWER).isEmpty());
        assertNull(rules.missingFor("pack/tower.structure.json"));
        rules.check(table -> table.toString().equals(ALL));
        String why = "\"loot\" names " + BOSS + ", but this world, the mods, the loot files and the game have no loot table of this name";
        assertEquals("[Structure file pack/tower.structure.json: " + why + "; no new pack:tower is placed in this world; this is looked at again when the world is loaded the next time]", warnings.toString());
        assertEquals("[" + why + "]", rules.against(type).toString());
        assertEquals("[" + why + "]", api.typeStatus(TOWER).reasons().toString());
        assertEquals(0, api.typeStatus(TOWER).largestSize(), "as for every type that is disabled");
        assertTrue(api.templateMarkers(TOWER).isEmpty());
        assertEquals(why, rules.missingFor("pack/tower.structure.json"));
        assertNull(api.requiredChunks(TOWER, 0, 0, net.minecraft.util.Rotation.NONE));
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), log(), null, null, null, null, null, null, rules);
        assertEquals("structure type pack:tower is disabled: " + why, planner.evaluateTest(null, ledger, type, 0, 0, null).notAttempted);
        for (int chunk = 0; chunk < 40; chunk++) {
            assertNull(planner.evaluate(null, ledger, chunk, 0, type).placement);
        }
        // The next world of the same game has the table.
        rules.reset();
        warnings.clear();
        assertTrue(rules.mayPlace(type));
        assertNull(rules.missingFor("pack/tower.structure.json"));
        rules.check(table -> true);
        assertTrue(rules.mayPlace(type) && api.typeStatus(TOWER).state() == com.mahghuuuls.structureabstractions.api.TypeStatus.State.ENABLED);
        assertTrue(warnings.isEmpty());
    }

    @Test
    void aTypeInPartsWithoutItsLootIsNotDecided() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH, ", \"underground\": [8, 40]");
        StructureType type = registry.get(TOWER);
        assertTrue(type.enabled() && type.builtInParts(), type.disabledReasons().toString());
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), log(), null, null, null, null, null, null, rules(registry, ALL));
        assertTrue(planner.decideIn(null, ledger, 0, 0, Collections.singletonList(type)).isEmpty());
        assertFalse(ledger.decided().decided(TOWER, 0, 0), "no chunk is used up, so the type can come there once its loot exists");
        // With its loot the chunk is looked at; here that fails, because the test has no land.
        new CandidatePlanner(new GenerationStats(), log(), null, null, null, null, null, null, rules(registry, ALL, BOSS))
                .decideIn(null, ledger, 0, 0, Collections.singletonList(type));
        assertTrue(ledger.decided().decided(TOWER, 0, 0));
    }

    @Test
    void aStructureThatWasBegunKeepsTheContentOfItsTemplate() throws IOException {
        tower(MARKERS);
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        Run run = new Run(registry);
        run.rules.check(table -> false);
        assertTrue(registry.get(TOWER).enabled(), "it is still built to its end");
        run.complete(p);
        assertEquals("[" + Items.DIAMOND + ", " + Items.DIAMOND + "]", items(at(p, 3, 1, 3)).toString());
        assertEquals("minecraft:chests/igloo_chest", table(at(p, 3, 1, 1)));
    }

    @Test
    void theGameIsAskedOncePerRun() throws IOException {
        tower(MARKERS);
        ServerRunRules rules = rules(start(BOTH), ALL);
        assertEquals(1, warnings.size());
        // A world that would answer otherwise is not looked into again: the mock has no save folder.
        rules.check(world);
        assertEquals(1, warnings.size());
    }

    private void change(String name, String text) throws IOException {
        Files.createDirectories(folder.resolve("pack"));
        Files.write(folder.resolve("pack/" + name + ".loot_change.json"), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String changeOf(String loot) {
        return "{\"format\": 1, \"type\": \"pack:tower\", \"loot\": " + loot + "}";
    }

    /** The tower as a type of a mod that puts a stick into the boss chest. */
    private DefinitionRegistry mod() {
        return load(StructureTypeSpec.builder().template(TOWER).chance(0.5).onMarker("boss", marker -> {
            handled++;
            TileEntityChest chest = (TileEntityChest) marker.world().getTileEntity(marker.pos());
            chest.setInventorySlotContents(0, new ItemStack(Items.STICK));
        }).build());
    }

    private int handled;

    @Test
    void aChangeReplacesWhatAModPutsIn() throws IOException {
        tower(MARKERS);
        DefinitionRegistry without = mod();
        Placement old = stand(without, Rotation.NONE);
        new Run(without).complete(old);
        assertEquals("[" + Items.STICK + "]", items(at(old, 1, 1, 1)).toString());
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        change("b", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        DefinitionRegistry registry = mod();
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("marker door"), "only the marker of the mod that has no handler");
        assertEquals(2, registry.lootChanges(TOWER).size());
        Run run = new Run(registry);
        run.complete(old);
        assertEquals("[" + Items.STICK + "]", items(at(old, 1, 1, 1)).toString(), "a tower that stood before keeps its chest");
        for (Rotation rotation : Rotation.values()) {
            handled = 0;
            Placement p = stand(registry, rotation);
            run.complete(p);
            assertEquals(1, handled, "the action of the mod still runs");
            assertEquals(BOSS, table(at(p, 1, 1, 1)));
            assertEquals(ALL, table(at(p, 3, 1, 3)));
            assertEquals(ALL, table(at(p, 3, 1, 1)));
        }
    }

    @Test
    void aChangeOfAllChestsAlsoTakesTheOnesThatAFileNames() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"minecraft:chests/jungle_temple\"}"));
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals("minecraft:chests/jungle_temple", table(at(p, 1, 1, 1)));
        change("a", changeOf("{\"markers\": {\"boss\": \"minecraft:chests/jungle_temple\"}}"));
        registry = start(BOTH);
        p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals("minecraft:chests/jungle_temple", table(at(p, 1, 1, 1)));
        assertEquals(ALL, table(at(p, 3, 1, 1)));
    }

    @Test
    void aChangeWithoutItsTableLeavesTheLootOfTheMod() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"pack:gone\"}"));
        change("b", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        DefinitionRegistry registry = mod();
        Placement p = stand(registry, Rotation.NONE);
        warnings.clear();
        Run run = new Run(registry);
        assertEquals("[Loot change pack/a.loot_change.json: \"loot\" names pack:gone, but this world, the mods, the loot files and the game have no loot table"
                + " of this name; it is not used in this world, and the chests of pack:tower keep the loot they had without it]", warnings.toString());
        assertTrue(run.rules.mayPlace(registry.get(TOWER)), "a type of a mod is never held back");
        run.complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)));
        assertEquals("minecraft:chests/igloo_chest", table(at(p, 3, 1, 1)));
    }

    @Test
    void mistakesInAChangeAreNamedAndTheLootStays() throws IOException {
        tower(MARKERS);
        String[][] wrong = {
                {changeOf("{\"markers\": {\"bos\": \"" + BOSS + "\"}}"), "names the marker \"bos\", which no template of the structure has"},
                {changeOf("{\"markers\": {\"door\": \"" + BOSS + "\"}}"), "has no block that can hold loot at it, at 2 1 0"},
                {changeOf("{\"all\": \"" + BOSS + "\"}").replace("pack:tower", "pack:towr"), "\"type\" names pack:towr, but no mod and no structure file has"},
                {changeOf("{\"all\": \"" + BOSS + "\"}").replace("\"pack:tower\"", "5"), "\"type\" must be the id of a structure type, such as \"mypack:crypt\"; it is 5"},
                {changeOf("{\"all\": \"" + BOSS + "\"}").replace("\"format\": 1", "\"format\": 2"), "format 2 was written for a newer version of the library"},
                {changeOf("{\"all\": \"" + BOSS + "\"}").replace("\"format\": 1, ", ""), "it needs \"format\""},
                {"{\"format\": 1, \"type\": \"pack:tower\"}", "it needs \"loot\""},
                {"{\"format\": 1, \"loot\": {\"all\": \"" + BOSS + "\"}}", "it needs \"type\""},
                {changeOf("{\"all\": \"" + BOSS + "\"}, \"chance\": 1"), "there is no setting \"chance\"; a loot change has"},
                {changeOf("{}"), "\"loot\" must be an object"},
                {"{", "line 1"}};
        for (String[] one : wrong) {
            change("a", one[0]);
            DefinitionRegistry registry = mod();
            List<String> said = new ArrayList<>(warnings);
            said.removeIf(line -> !line.startsWith("Loot change "));
            assertEquals(1, said.size(), one[0] + warnings);
            assertTrue(said.get(0).contains("a.loot_change.json: ") && said.get(0).contains(one[1]), said.get(0));
            assertTrue(registry.get(TOWER).enabled() && registry.lootChanges(TOWER).isEmpty());
            Placement p = stand(registry, Rotation.NONE);
            new Run(registry).complete(p);
            assertEquals("[" + Items.STICK + "]", items(at(p, 1, 1, 1)).toString());
            change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
            assertTrue(registry.checkFiles("pack:a", null).get(0).problems.isEmpty(), "corrected on the disk");
            assertFalse(registry.files().get(0).problems.isEmpty(), "but it counts from the next start");
        }
    }

    @Test
    void ofTwoChangesOfTheSameChestsTheFirstByNameIsUsed() throws IOException {
        tower(MARKERS);
        change("b", changeOf("{\"all\": \"" + BOSS + "\"}"));
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        change("c", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        change("d", changeOf("{\"markers\": {\"boss\": \"" + ALL + "\"}}"));
        DefinitionRegistry registry = mod();
        List<String> states = new ArrayList<>();
        registry.files().forEach(file -> states.add(file.name + " " + file.problems));
        assertEquals("[pack/a.loot_change.json [], pack/b.loot_change.json [it gives loot to all chests of pack:tower, and so does pack/a.loot_change.json; of two"
                + " such files only the one whose name comes first can count, also in a world without its loot table], pack/c.loot_change.json [], pack/d.loot_change.json [it gives loot to the chests at the marker \"boss\" of"
                + " pack:tower, and so does pack/c.loot_change.json; of two such files only the one whose name comes first can count, also in a world without"
                + " its loot table]]", states.toString());
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)));
        assertEquals(ALL, table(at(p, 3, 1, 1)));
    }

    @Test
    void ofSeveralMarkersAtOneChestTheChangeWinsAndThenTheFirstFile() throws IOException {
        tower("{\"format\": 2, \"markers\": [{\"name\": \"x\", \"pos\": [1,1,1]}, {\"name\": \"boss\", \"pos\": [1,1,1]}, {\"name\": \"y\", \"pos\": [1,1,1]}]}");
        change("a", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        DefinitionRegistry registry = start("{\"markers\": {\"x\": \"" + ALL + "\"}}");
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)), "the change, not the file of the type");
        change("b", changeOf("{\"markers\": {\"x\": \"minecraft:chests/jungle_temple\"}}"));
        registry = mod();
        assertEquals(2, registry.lootChanges(TOWER).size());
        String note = "the marker \"x\" and the marker \"boss\" of pack/a.loot_change.json are at the same chest, at 1 1 1 of template pack:tower; there pack/a.loot_change.json goes first,"
                + " as its name does, unless its loot table does not exist";
        assertTrue(warnings.contains("Loot change pack/b.loot_change.json: " + note), warnings.toString());
        assertEquals("[" + note + "]", registry.checkFiles("pack:b", null).get(0).notes.toString());
        assertTrue(registry.checkFiles("pack:a", null).get(0).notes.isEmpty());
        change("c", changeOf("{\"markers\": {\"y\": \"minecraft:chests/jungle_temple\"}}"));
        assertEquals("[]", registry.checkFiles("pack:c", null).get(0).problems.toString());
        assertEquals(1, registry.checkFiles("pack:c", null).get(0).notes.size(), "one note for each file, although two others name the chest");
        Files.delete(folder.resolve("pack/c.loot_change.json"));
        p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)), "the file whose name comes first");
    }

    @Test
    void theCheckLooksForTheTablesInThisWorldAndInTheFilesAsTheyAreNow() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"pack:gone\"}"));
        change("b", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        DefinitionRegistry registry = start(BOTH.replace(BOSS, "pack:lost"));
        ServerRunRules rules = rules(registry, ALL, BOSS);
        String why = " but this world, the mods, the loot files and the game have no loot table of this name";
        assertEquals("[\"loot\" names pack:gone," + why + "]", rules.checkFiles("pack/a.loot_change.json").get(0).problems.toString());
        assertEquals("[]", rules.checkFiles("pack/b.loot_change.json").get(0).problems.toString());
        assertEquals("[\"loot\" names pack:lost," + why + "]", rules.checkFiles("pack/tower.structure.json").get(0).problems.toString());
        assertEquals("[\"loot\" names pack:lost," + why + "]", rules.validate(TOWER).problems.toString());
        assertEquals("[]", registry.validate(TOWER, null).problems.toString(), "without a world nobody knows");
        // A type that is held back does not hide what is wrong with the changes for it.
        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(rules.missingFor("pack/a.loot_change.json").contains("pack:gone") && rules.missingFor("pack/tower.structure.json").contains("pack:lost"));
        assertNull(rules.missingFor("pack/b.loot_change.json"));
        // A loot file that came after the start counts for the check, and one with a mistake does not.
        write("pack/gone.loot.json", "{\"pools\": [}");
        assertTrue(rules.checkFiles("pack/a.loot_change.json").get(0).problems.get(0).endsWith(" that the game can use; a loot file has the name, see the files command"));
        write("pack/gone.loot.json", "{\"pools\": []}");
        write("pack/lost.loot.json", "{\"pools\": []}");
        assertEquals("[]", rules.checkFiles("pack/a.loot_change.json").get(0).problems.toString());
        assertEquals("[]", rules.checkFiles("pack/tower.structure.json").get(0).problems.toString());
        assertTrue(rules.missingFor("pack/a.loot_change.json") != null, "until the next start");
        rules.reset();
        Files.delete(folder.resolve("pack/gone.loot.json"));
        assertEquals("[]", rules.checkFiles("pack/a.loot_change.json").get(0).problems.toString(), "without a world nobody knows");
    }

    @Test
    void aTypeKeepsItsOwnLootWhenTheTableOfAChangeIsMissing() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"pack:gone\"}"));
        DefinitionRegistry registry = start(BOTH);
        Placement p = stand(registry, Rotation.NONE);
        new Run(registry).complete(p);
        assertEquals(BOSS, table(at(p, 1, 1, 1)));
        assertEquals(ALL, table(at(p, 3, 1, 1)));
    }

    @Test
    void aMarkerThatAChangeNamesIsNotSaidToDoNothing() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"markers\": {\"boss\": \"" + BOSS + "\"}}"));
        DefinitionRegistry registry = start(null);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("marker door"), warnings.get(0));
        assertEquals(1, registry.checkFiles("pack/tower.structure.json", null).get(0).notes.size());
        assertEquals(1, registry.validate(TOWER, null).warnings.size());
        // The check takes the changes as they are now too.
        Files.delete(folder.resolve("pack/a.loot_change.json"));
        assertEquals(2, registry.checkFiles("pack/tower.structure.json", null).get(0).notes.size());
        assertEquals(2, registry.validate(TOWER, null).warnings.size());
    }

    @Test
    void aChangeOfATypeThatIsOffIsRefusedUntilTheTypeIsCorrected() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"" + BOSS + "\"}"));
        DefinitionRegistry registry = start(null, ", \"spacng\": 4");
        assertTrue(registry.lootChanges(TOWER).isEmpty());
        List<String> problems = registry.files().stream().filter(f -> f.name.equals("pack/a.loot_change.json")).findFirst().get().problems;
        assertEquals("[\"type\" names pack:tower, which is disabled itself; correct that first]", problems.toString());
        // The check reads both files as they are now.
        write("pack/tower.structure.json", "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5}");
        assertEquals("[]", registry.checkFiles("pack/a.loot_change.json", null).get(0).problems.toString());
        change("a", changeOf("{\"all\": \"" + BOSS + "\"}").replace("pack:tower", "a:tower"));
        assertTrue(registry.checkFiles("pack/a.loot_change.json", null).get(0).problems.get(0).contains("has one letter before the colon"));
    }

    private void write(String name, String text) throws IOException {
        Files.write(folder.resolve(name), text.getBytes(StandardCharsets.UTF_8));
    }

    /** The game can load chunks before it says that the world is loaded, so before anybody asked the rules. */
    @Test
    void aWaitingChestIsLookedIntoWithTheRulesOfTheWorldAlsoBeforeTheWorldIsSaidToBeLoaded() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        DefinitionRegistry registry = mod();
        Placement p = stand(registry, Rotation.NONE);
        BlockPos diamonds = at(p, 3, 1, 3);
        world.missing.add((diamonds.getX() >> 4) + " " + (diamonds.getZ() >> 4));
        new Run(registry).complete(p);
        assertFalse(p.pendingHandoffs().isEmpty());
        world.missing.clear();
        chest(diamonds).setInventorySlotContents(9, new ItemStack(Items.STICK));
        world.folder = folder.resolve("world").toFile();
        PlacedTemplates placed = new PlacedTemplates(registry);
        ServerRunRules rules = new ServerRunRules(registry, new OwnLootTables(Collections.<ResourceLocation, String>emptyMap(), warnings::add), warnings::add);
        ChestLoot chests = new ChestLoot(placed, rules, log());
        chests.loaded(world, p, world.getChunk(diamonds));
        new MarkerHandoff(placed, chests, new GenerationStats(), log()).handOffQueued(world, ledger, p, diamonds.getX() >> 4, diamonds.getZ() >> 4);
        assertEquals(3, items(diamonds).size(), "somebody's stick, and the diamonds beside it");
        assertEquals(ALL, table(at(p, 3, 1, 1)));
    }

    /** The action of a mod runs in land that is loaded and reaches a chest in land that is not. */
    @Test
    void whatAnActionPutIntoAChestInLandThatIsNotLoadedGoesToo() throws IOException {
        tower("{\"format\": 2, \"markers\": [{\"name\": \"door\", \"pos\": [2,1,0]}]}");
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        List<BlockPos> chests = new ArrayList<>();
        Run[] run = new Run[1];
        Placement[] placed = new Placement[1];
        DefinitionRegistry registry = load(StructureTypeSpec.builder().template(TOWER).chance(0.5).onMarker("door", marker -> {
            // As when the action asks for the block, and the game loads its chunk.
            BlockPos far = chests.get(0);
            world.missing.clear();
            run[0].chests.loaded(world, placed[0], world.getChunk(far));
            chest(far).setInventorySlotContents(0, new ItemStack(Items.STICK));
        }).build());
        shift = 13;
        Placement p = stand(registry, Rotation.NONE);
        placed[0] = p;
        run[0] = new Run(registry);
        BlockPos far = at(p, 3, 1, 3);
        assertEquals((at(p, 2, 1, 0).getX() >> 4) + 1, far.getX() >> 4);
        chests.add(far);
        world.missing.add((far.getX() >> 4) + " " + (far.getZ() >> 4));
        run[0].complete(p);
        assertTrue(items(far).contains(Items.STICK));
        run[0].handoff.handOffQueued(world, ledger, p, far.getX() >> 4, far.getZ() >> 4);
        assertEquals(ALL, table(far));
    }

    @Test
    void aChangeThatComesOrGoesWhileAStructureIsUnfinishedLeavesNoChestEmpty() throws IOException {
        tower(MARKERS);
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        Placement p = stand(mod(), Rotation.NONE);
        Files.delete(folder.resolve("pack/a.loot_change.json"));
        DefinitionRegistry gone = mod();
        new Run(gone).complete(p);
        assertEquals("[" + Items.STICK + "]", items(at(p, 1, 1, 1)).toString());
        assertEquals("[" + Items.DIAMOND + ", " + Items.DIAMOND + "]", items(at(p, 3, 1, 3)).toString());
        Placement q = stand(gone, Rotation.NONE);
        change("a", changeOf("{\"all\": \"" + ALL + "\"}"));
        new Run(mod()).complete(q);
        assertEquals(ALL, table(at(q, 1, 1, 1)));
        assertEquals(ALL, table(at(q, 3, 1, 3)));
    }
}
