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
        rules.reset();
        assertEquals("pack/tower.structure.json: on", command.files(files).get(0));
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
}
