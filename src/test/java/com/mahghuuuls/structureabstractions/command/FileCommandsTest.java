package com.mahghuuuls.structureabstractions.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.generation.HeldBack;
import com.mahghuuuls.structureabstractions.generation.ServerRunRules;

import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** What the commands say about a structure file whose loot the world does not have. */
class FileCommandsTest {

    @TempDir
    Path folder;

    @BeforeAll
    static void game() {
        Bootstrap.register();
    }

    @Test
    void filesAndValidateSayThatTheTypeIsOffInThisWorld() throws Exception {
        BlockFiles game = new BlockFiles();
        HeldBack.tower(game, folder);
        DefinitionRegistry registry = new DefinitionRegistry(HeldBack.silent());
        registry.closeAndLoad(game, game, new PackTemplates(folder.toFile()));
        ServerRunRules rules = new ServerRunRules(registry, null, line -> { });
        RootCommand command = new RootCommand(registry, rules, null, null, null, null, null, false, null, null);
        AuthoringCommands authoring = new AuthoringCommands(registry, rules);
        String[] files = {"files"};
        String[] validate = {"validate", "type", "pack:tower"};
        assertEquals("pack/tower.structure.json: on", command.files(files).get(0));
        assertTrue(authoring.validate(null, validate).get(0).contains("It is enabled now"));
        HeldBack.withoutTables(rules);
        List<String> lines = command.files(files);
        assertEquals("pack/tower.structure.json: off in this world", lines.get(0));
        assertTrue(lines.get(1).startsWith("  problem: \"loot\" names pack:gone, but this world"), lines.get(1));
        lines = authoring.validate(null, validate);
        assertTrue(lines.get(0).contains("It is disabled in this world."), lines.get(0));
        assertTrue(lines.get(1).startsWith("problem in this world: \"loot\" names pack:gone"), lines.get(1));
        assertEquals(1, lines.stream().filter(line -> line.contains("pack:gone")).count(), "said once: " + lines);
        // What is wrong beside the loot is not hidden.
        Files.write(folder.resolve("pack/tower.structure.json"),
                "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 2, \"loot\": {\"all\": \"pack:gone\"}}".getBytes(StandardCharsets.UTF_8));
        lines = authoring.validate(null, validate);
        assertTrue(lines.get(1).startsWith("problem in this world: \"loot\" names pack:gone"), lines.toString());
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("problem: chance 2.0 is outside")), lines.toString());
        rules.reset();
        assertEquals("pack/tower.structure.json: on", command.files(files).get(0));
    }

    @Test
    void inspectSaysThatAMarkerOfAPlannedStructureIsALootChest() throws Exception {
        BlockFiles game = new BlockFiles();
        HeldBack.tower(game, folder);
        Files.write(folder.resolve("pack/tower.sa.json"), ("{\"format\": 2, \"markers\": [{\"name\": \"boss\", \"pos\": [1,1,1]},"
                + " {\"name\": \"door\", \"pos\": [2,1,0]}]}").getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("pack/tower.structure.json"),
                "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5, \"loot\": {\"markers\": {\"boss\": \"pack:gone\"}}}".getBytes(StandardCharsets.UTF_8));
        DefinitionRegistry registry = new DefinitionRegistry(HeldBack.silent());
        registry.closeAndLoad(game, game, new PackTemplates(folder.toFile()));
        ServerRunRules rules = new ServerRunRules(registry, null, line -> { });
        HeldBack.withTables(rules);
        RootCommand command = new RootCommand(registry, rules, null, null, null, null, null, false, null, null);
        List<String> lines = command.markers(HeldBack.world(), HeldBack.unfinished(registry), registry.get(new ResourceLocation("pack:tower")).templates().get(0));
        assertEquals("[marker boss at 1 61 1 facing north, a loot chest, marker door at 2 61 0 facing north, no handler]", lines.toString());
    }

    @Test
    void aLootChangeWithoutItsTableIsOffInThisWorldAndTypesDoesNotNameIt() throws Exception {
        BlockFiles game = new BlockFiles();
        HeldBack.tower(game, folder);
        Files.write(folder.resolve("pack/tower.structure.json"), "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5}".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("pack/a.loot_change.json"), "{\"format\": 1, \"type\": \"pack:tower\", \"loot\": {\"all\": \"pack:gone\"}}".getBytes(StandardCharsets.UTF_8));
        DefinitionRegistry registry = new DefinitionRegistry(HeldBack.silent());
        registry.closeAndLoad(game, game, new PackTemplates(folder.toFile()));
        ServerRunRules rules = new ServerRunRules(registry, null, line -> { });
        RootCommand command = new RootCommand(registry, rules, null, null, null, null, null, false, null, null);
        String[] files = {"files"};
        assertEquals("pack/a.loot_change.json: on", command.files(files).get(1));
        assertTrue(command.types().get(1).endsWith(", loot changed by pack/a.loot_change.json"), command.types().get(1));
        HeldBack.withoutTables(rules);
        List<String> lines = command.files(files);
        assertEquals("pack/tower.structure.json: on", lines.get(0));
        assertEquals("pack/a.loot_change.json: off in this world", lines.get(1));
        assertTrue(lines.get(2).startsWith("  problem: \"loot\" names pack:gone, but this world"), lines.get(2));
        assertTrue(command.types().get(0).startsWith("pack:tower: enabled"), "a type of its own is not held back by a change");
        assertFalse(command.types().get(1).contains("loot changed"), command.types().get(1));
        lines = command.files(new String[] {"files", "check"});
        assertEquals("pack/tower.structure.json: no problems", lines.get(0));
        assertEquals("pack/a.loot_change.json: 1 problem(s)", lines.get(1));
        assertTrue(lines.get(2).startsWith("  problem: \"loot\" names pack:gone, but this world"), lines.get(2));
        rules.reset();
        assertTrue(command.types().get(1).endsWith(", loot changed by pack/a.loot_change.json"));
    }

    @Test
    void aFileThatIsGoneIsSaidToCountOnlyWhenItWasOn() throws Exception {
        BlockFiles game = new BlockFiles();
        HeldBack.tower(game, folder);
        Files.write(folder.resolve("pack/wrong.structure.json"), "{\"format\": 1}".getBytes(StandardCharsets.UTF_8));
        DefinitionRegistry registry = new DefinitionRegistry(HeldBack.silent());
        registry.closeAndLoad(game, game, new PackTemplates(folder.toFile()));
        ServerRunRules rules = new ServerRunRules(registry, null, line -> { });
        RootCommand command = new RootCommand(registry, rules, null, null, null, null, null, false, null, null);
        Files.delete(folder.resolve("pack/tower.structure.json"));
        Files.delete(folder.resolve("pack/wrong.structure.json"));
        assertTrue(command.files(new String[] {"files", "check", "pack:tower"}).get(0).contains("What it said counts until the next start"));
        assertEquals("The file pack:wrong is gone. It was off already, so nothing changes.", command.files(new String[] {"files", "check", "pack:wrong"}).get(0));
    }
}
