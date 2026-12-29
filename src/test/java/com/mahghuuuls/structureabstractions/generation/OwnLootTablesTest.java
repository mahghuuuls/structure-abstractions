package com.mahghuuuls.structureabstractions.generation;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.loot.LootContext;
import net.minecraft.world.storage.loot.LootTable;
import net.minecraft.world.storage.loot.LootTableManager;
import net.minecraft.world.storage.loot.RandomValueRange;
import net.minecraft.world.storage.loot.conditions.LootCondition;
import net.minecraft.world.storage.loot.functions.LootFunction;
import net.minecraft.world.storage.loot.functions.LootFunctionManager;
import net.minecraft.world.storage.loot.functions.SetCount;
import net.minecraftforge.event.LootTableLoadEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The loot tables of the pack template folder, in the game's own managers of loot tables. */
class OwnLootTablesTest {

    private static final ResourceLocation EGG = new ResourceLocation("mypack:egg");
    /** One dragon egg, and 3 to 8 gold ingots. */
    private static final String TABLE = "{\"pools\": ["
            + "{\"rolls\": 1, \"entries\": [{\"type\": \"item\", \"name\": \"minecraft:dragon_egg\", \"weight\": 1}]},"
            + "{\"rolls\": 1, \"entries\": [{\"type\": \"item\", \"name\": \"minecraft:gold_ingot\", \"weight\": 1,"
            + " \"functions\": [{\"function\": \"minecraft:set_count\", \"count\": {\"min\": 3, \"max\": 8}}]}]}]}";

    @TempDir
    Path folder;
    private final List<String> warnings = new ArrayList<>();
    private final BlockFiles game = new BlockFiles();

    @BeforeAll
    static void game() {
        Bootstrap.register();
    }

    private DefinitionRegistry start() {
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
        registry.closeAndLoad(game, game, new PackTemplates(folder.resolve("templates").toFile()));
        return registry;
    }

    private OwnLootTables own() {
        return new OwnLootTables(start().lootFiles(), warnings::add);
    }

    private void write(String name, String text) throws IOException {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private LootTableManager world(String name) {
        return new LootTableManager(folder.resolve(name).toFile());
    }

    /** What the game posts while it makes a manager. */
    private static void loads(OwnLootTables own, LootTableManager manager) {
        own.onTableLoaded(new LootTableLoadEvent(new ResourceLocation("minecraft:chests/igloo_chest"), LootTable.EMPTY_LOOT_TABLE, manager));
    }

    private static String nested(int levels) {
        return String.join("", java.util.Collections.nCopies(levels, "[")) + String.join("", java.util.Collections.nCopies(levels, "]"));
    }

    /** A table whose item has a tag with this value. */
    private static String withTag(String value) {
        return "{\"pools\": [{\"rolls\": 1, \"entries\": [{\"type\": \"item\", \"name\": \"minecraft:stone\", \"weight\": 1, \"functions\": "
                + "[{\"function\": \"set_nbt\", \"tag\": \"{a:" + value + "}\"}]}]}]}";
    }

    @Test
    void whatIsRightIsTaken() throws IOException {
        for (String right : new String[] {"{\"pools\": []}", withTag(nested(60)), withTag("\\\"[[[\\\"")}) {
            write("templates/mypack/egg.loot.json", right);
            assertEquals(1, start().lootFiles().size(), right + warnings);
            assertTrue(warnings.isEmpty(), warnings.toString());
        }
    }

    private static List<ItemStack> roll(LootTableManager manager, long seed) {
        return manager.getLootTableFromLocation(EGG).generateLootForPools(new Random(seed), new LootContext(0, null, manager, null, null, null));
    }

    @Test
    void everyWorldHasTheTable() throws IOException {
        write("templates/mypack/egg.loot.json", TABLE);
        OwnLootTables own = own();
        assertTrue(own.has(EGG) && !own.has(new ResourceLocation("mypack:eggs")));
        for (String name : new String[] {"one", "two"}) {
            LootTableManager manager = world(name);
            loads(own, manager);
            for (int seed = 0; seed < 40; seed++) {
                List<ItemStack> loot = roll(manager, seed);
                assertEquals(2, loot.size());
                assertEquals(Item.getItemFromBlock(Blocks.DRAGON_EGG), loot.get(0).getItem());
                assertEquals(1, loot.get(0).getCount());
                assertEquals(Items.GOLD_INGOT, loot.get(1).getItem());
                assertTrue(loot.get(1).getCount() >= 3 && loot.get(1).getCount() <= 8);
            }
        }
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void theTableOfTheWorldWins() throws IOException {
        write("templates/mypack/egg.loot.json", TABLE);
        write("one/mypack/egg.json", "{\"pools\": []}");
        OwnLootTables own = own();
        LootTableManager one = world("one");
        LootTableManager two = world("two");
        for (int i = 0; i < 3; i++) {
            loads(own, one);
            loads(own, two);
        }
        assertTrue(roll(one, 1).isEmpty());
        assertEquals(2, roll(two, 1).size());
        assertEquals("[Loot file mypack/egg.loot.json is not used: this world has a loot table mypack:egg, and that one counts]", warnings.toString());
        // Taken out of the world, and the game loads its tables again.
        Files.delete(folder.resolve("one/mypack/egg.json"));
        one.reloadLootTables();
        loads(own, one);
        assertEquals(2, roll(one, 1).size());
    }

    @Test
    void theTableOfTheGameOrAModWins() throws IOException {
        write("templates/minecraft/chests/igloo_chest.loot.json", TABLE);
        OwnLootTables own = own();
        LootTableManager one = world("one");
        ResourceLocation igloo = new ResourceLocation("minecraft:chests/igloo_chest");
        LootTable games = one.getLootTableFromLocation(igloo);
        loads(own, one);
        assertSame(games, one.getLootTableFromLocation(igloo));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("Loot file minecraft/chests/igloo_chest.loot.json is not used: the game or a mod has a loot table"), warnings.get(0));
    }

    @Test
    void theTableComesBackAfterAReloadThatPostsNothing() throws IOException {
        write("templates/mypack/egg.loot.json", TABLE);
        OwnLootTables own = own();
        LootTableManager one = world("one");
        loads(own, one);
        one.reloadLootTables();
        own.giveTo(one, false);
        assertEquals(2, roll(one, 1).size());
        // Somebody asked while the table was away, and the game keeps its empty answer.
        one.reloadLootTables();
        assertTrue(roll(one, 1).isEmpty());
        own.giveTo(one, false);
        assertEquals(2, roll(one, 1).size());
        LootTable mine = one.getLootTableFromLocation(EGG);
        own.giveTo(one, false);
        assertSame(mine, one.getLootTableFromLocation(EGG));
    }

    @Test
    void aManagerThatFailsCostsOneLineAndNoOther() throws Exception {
        write("templates/mypack/egg.loot.json", TABLE);
        OwnLootTables own = own();
        LootTableManager broken = world("one");
        for (java.lang.reflect.Field field : LootTableManager.class.getDeclaredFields()) {
            if (field.getType() == com.google.common.cache.LoadingCache.class) {
                field.setAccessible(true);
                field.set(broken, null);
            }
        }
        for (int i = 0; i < 3; i++) {
            own.giveTo(broken, true);
        }
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("The loot files of the pack template folder cannot be given to one of the game's loot table managers"), warnings.get(0));
        // Another manager gets them all the same, and only the one of the server counts for what is placed.
        LootTableManager good = world("two");
        loads(own, good);
        assertEquals(2, roll(good, 1).size());
        assertTrue(own.has(EGG));
        own.prepare(new SmallWorld(good));
        assertTrue(own.has(EGG));
        assertNull(own.notUsed("mypack/egg.loot.json"));
        own.reset();
        own.prepare(new SmallWorld(broken));
        assertFalse(own.has(EGG));
        assertTrue(own.notUsed("mypack/egg.loot.json").startsWith("it cannot be given to the game: "));
        // The next server of the same game.
        own.reset();
        own.prepare(new SmallWorld(world("three")));
        assertTrue(own.has(EGG));
    }

    @Test
    void anEventWithoutAManagerIsNoFailure() throws IOException {
        write("templates/mypack/egg.loot.json", TABLE);
        OwnLootTables own = own();
        loads(own, null);
        LootTableManager one = world("one");
        loads(own, one);
        assertEquals(2, roll(one, 1).size());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    /** Part of another mod that fails, at once or only later. */
    private static final class Fails extends LootFunction.Serializer<LootFunction> {
        private static boolean now;

        private Fails() {
            super(new ResourceLocation("test:fails"), LootFunction.class);
        }

        @Override
        public void serialize(JsonObject object, LootFunction function, JsonSerializationContext context) {
        }

        @Override
        public LootFunction deserialize(JsonObject object, JsonDeserializationContext context, LootCondition[] conditions) {
            if (now) {
                throw new NoClassDefFoundError("other/mod/Thing");
            }
            return new SetCount(conditions, new RandomValueRange(1));
        }
    }

    @Test
    void aFileThatFailsInTheCodeOfAnotherModCostsOnlyItself() throws IOException {
        LootFunctionManager.registerFunction(new Fails());
        write("templates/mypack/egg.loot.json", TABLE);
        write("templates/mypack/other.loot.json", TABLE.replace("minecraft:set_count", "test:fails").replace("\"set_count", "\"test:fails"));
        ResourceLocation other = new ResourceLocation("mypack:other");
        try {
            Fails.now = true;
            DefinitionRegistry registry = start();
            assertEquals("[mypack:egg]", registry.lootFiles().keySet().toString());
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains("other.loot.json") && warnings.get(0).contains("NoClassDefFoundError: other/mod/Thing"), warnings.get(0));
            // Sound when the game starts, and it fails when a world is there.
            Fails.now = false;
            OwnLootTables own = own();
            Fails.now = true;
            LootTableManager one = world("one");
            own.prepare(new SmallWorld(one));
            assertTrue(own.has(EGG));
            assertFalse(own.has(other), "so its types are held back");
            assertEquals(2, roll(one, 1).size());
            loads(own, one);
            assertFalse(own.has(other));
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).startsWith("Loot file mypack/other.loot.json is not used: the game cannot read it"), warnings.get(0));
        } finally {
            Fails.now = false;
        }
    }

    @Test
    void aFileThatTheWorldReplacesIsNamedAsNotUsed() throws IOException {
        write("templates/mypack/egg.loot.json", TABLE);
        write("one/mypack/egg.json", "{\"pools\": []}");
        OwnLootTables own = own();
        assertNull(own.notUsed("mypack/egg.loot.json"), "no world is there");
        own.prepare(new SmallWorld(world("one")));
        assertEquals("this world has a loot table mypack:egg, and that one counts", own.notUsed("mypack/egg.loot.json"));
        assertNull(own.notUsed("mypack/other.loot.json"));
        assertTrue(own.has(EGG), "somebody has the table");
        own.reset();
        assertNull(own.notUsed("mypack/egg.loot.json"));
        own.prepare(new SmallWorld(world("two")));
        assertNull(own.notUsed("mypack/egg.loot.json"));
        // The first world is opened again in the same game: its log says it again.
        assertEquals(1, warnings.size(), warnings.toString());
        own.reset();
        own.prepare(new SmallWorld(world("one")));
        assertEquals(2, warnings.size(), warnings.toString());
    }

    /** A type of a file is placed only where the game has its loot, and the files say why not. */
    @Test
    void theRulesOfARunAskTheTablesOfTheFiles() throws IOException {
        String type = "{\"format\": 1, \"template\": \"pack:tower\", \"chance\": 0.5, \"loot\": {\"all\": \"mypack:egg\"}}";
        game.put("pack:tower", 5, 6, 5, null, "1,1,1 chest");
        write("templates/mypack/tower.structure.json", type);
        write("templates/mypack/egg.loot.json", TABLE);
        DefinitionRegistry registry = start();
        ServerRunRules rules = rules(registry, "one");
        assertTrue(rules.mayPlace(registry.get(new ResourceLocation("mypack:tower"))), warnings.toString());
        assertNull(rules.missingFor("mypack/egg.loot.json"));
        // Whoever asks before a new type is placed may be the first to look into the world.
        write("templates/mypack/tower.structure.json", type.replace("mypack:egg", "mypack:lost"));
        registry = start();
        rules = new ServerRunRules(registry, new OwnLootTables(registry.lootFiles(), warnings::add), warnings::add);
        StructureType lost = registry.get(new ResourceLocation("mypack:tower"));
        assertEquals("[]", rules.against(lost).toString(), "before a world is there");
        assertTrue(rules.against(worldIn("one"), lost).toString().contains("mypack:lost"));
        write("templates/mypack/tower.structure.json", type);
        registry = start();
        // A world with a table of the same name.
        write("two/data/loot_tables/mypack/egg.json", "{\"pools\": []}");
        rules = rules(registry, "two");
        assertTrue(rules.mayPlace(registry.get(new ResourceLocation("mypack:tower"))));
        assertEquals("this world has a loot table mypack:egg, and that one counts", rules.missingFor("mypack/egg.loot.json"));
        // A file with a mistake is a file of this name all the same.
        write("templates/mypack/egg.loot.json", "{\"pools\": null}");
        registry = start();
        rules = rules(registry, "one");
        assertFalse(rules.mayPlace(registry.get(new ResourceLocation("mypack:tower"))));
        assertTrue(rules.missingFor("mypack/tower.structure.json").endsWith("a loot file has the name, see the files command"), rules.missingFor("mypack/tower.structure.json"));
    }

    /** The tables of the game need no file, and a structure file is not a loot file of the same name. */
    @Test
    void aTableOfTheGameIsThereAndAStructureFileIsNoLootFile() throws IOException {
        String type = "{\"format\": 1, \"template\": \"pack:tower\", \"chance\": 0.5, \"loot\": {\"all\": \"%s\"}}";
        game.put("pack:tower", 5, 6, 5, null, "1,1,1 chest");
        write("templates/mypack/tower.structure.json", String.format(type, "minecraft:chests/simple_dungeon"));
        DefinitionRegistry registry = start();
        assertTrue(rules(registry, "one").mayPlace(registry.get(new ResourceLocation("mypack:tower"))), warnings.toString());
        write("templates/mypack/tower.structure.json", String.format(type, "mypack:tower"));
        registry = start();
        String missing = rules(registry, "one").missingFor("mypack/tower.structure.json");
        assertTrue(missing.contains("mypack:tower") && !missing.contains("a loot file has the name"), missing);
    }

    @Test
    void everyNullIsNamedOnOneShortLine() throws IOException {
        String name = String.join("", java.util.Collections.nCopies(500, "x"));
        write("templates/mypack/egg.loot.json", "{\"pools\": null, \"a\\nb\": null, \"" + name + "\": [null, {\"rolls\": null}]}");
        java.util.List<String> problems = start().files().get(0).problems;
        assertEquals(4, problems.size(), problems.toString());
        assertTrue(problems.get(1).startsWith("\"a\\nb\" in it is null"), problems.get(1));
        write("templates/mypack/egg.loot.json", "{\"pools\": [], \"" + name + "\": null}");
        String line = start().files().get(0).problems.get(0);
        assertTrue(line.length() < 100 && line.contains("xxx...\" in it is null"), line);
    }

    private SmallWorld worldIn(String name) {
        SmallWorld world = new SmallWorld(new LootTableManager(folder.resolve(name + "/data/loot_tables").toFile()));
        world.folder = folder.resolve(name).toFile();
        return world;
    }

    private ServerRunRules rules(DefinitionRegistry registry, String name) {
        SmallWorld world = worldIn(name);
        ServerRunRules rules = new ServerRunRules(registry, new OwnLootTables(registry.lootFiles(), warnings::add), warnings::add);
        rules.check(world);
        return rules;
    }

    @Test
    void aMistakeIsNamedAndCountsUntilTheNextStart() throws IOException {
        String[][] wrong = {
                {"{\"pools\": [", "line 1"},
                {TABLE.replace("dragon_egg", "dragon_eg"), "dragon_eg"},
                {TABLE.replace("set_count", "set_cont"), "set_cont"},
                {TABLE.replace("\"rolls\": 1", "\"rols\": 1"), "rolls"},
                {"{\"pools\": 5}", "table: Expected BEGIN_ARRAY but was NUMBER"},
                {"[]", "object"},
                {"{}", "it has no \"pools\""},
                {TABLE.replace("\"pools\"", "\"pool\""), "it has no \"pools\""},
                {TABLE.replaceFirst("\\{", "{\"pools\": [], "), "\"pools\" stands twice"},
                {"{\"pools\": [{\"rolls\": 1, \"entries\": [null]}]}", "a list in it has the entry null"},
                {TABLE.replaceFirst("\"rolls\": 1", "\"rolls\": null"), "\"rolls\" in it is null"},
                {"{\"pools\": null}", "\"pools\" in it is null"},
                {TABLE.replaceFirst("\"weight\": 1", "\"weight\": 1, \"functions\": null"), "null"},
                {withTag(nested(65)), "nested in more than 64 levels"},
                {withTag(nested(100_000)), "nested in more than 64 levels"},
                {TABLE.replace("set_count", String.join("", java.util.Collections.nCopies(100_000, "x"))), "xxx..."},
                {"", "empty"}};
        for (String[] one : wrong) {
            write("templates/mypack/egg.loot.json", one[0]);
            DefinitionRegistry registry = start();
            assertTrue(registry.lootFiles().isEmpty(), one[0]);
            assertEquals(1, warnings.size(), one[0] + warnings);
            assertTrue(warnings.get(0).startsWith("Loot file ") && warnings.get(0).contains("egg.loot.json") && warnings.get(0).contains(one[1]), warnings.get(0));
            assertTrue(warnings.get(0).length() < 1000, "a line is not longer than somebody reads");
            assertEquals(1, registry.files().get(0).problems.size());
            assertEquals(registry.files().get(0).problems, registry.checkFiles("mypack:egg", null).get(0).problems);
            write("templates/mypack/egg.loot.json", TABLE);
            assertTrue(registry.checkFiles("mypack:egg", null).get(0).problems.isEmpty() && registry.checkFiles(null, null).size() == 1);
            assertEquals(1, registry.files().get(0).problems.size(), "it counts from the next start");
            assertTrue(registry.lootFiles().isEmpty());
        }
        write("templates/mypack/egg.loot.json", TABLE);
        assertNotSame(null, start().lootFiles().get(EGG));
    }

    @Test
    void aNameThatTheGameDoesNotTakeIsRefused() throws IOException {
        write("templates/mypack/egg.old.loot.json", TABLE);
        DefinitionRegistry registry = start();
        assertTrue(registry.lootFiles().isEmpty() && registry.files().size() == 1);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("egg.old.loot.json"), warnings.get(0));
    }
}
