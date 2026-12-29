package com.mahghuuuls.structureabstractions.generation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.TemplateFiles;

import net.minecraft.util.ResourceLocation;

/** For tests of other packages: a structure file whose loot table a world does not have. */
public final class HeldBack {

    private HeldBack() {
    }

    /** Writes the tower {@code pack:tower} with a chest and the loot {@code pack:gone} into a pack template folder. */
    public static void tower(BlockFiles game, Path folder) throws IOException {
        game.put("pack:tower", 5, 6, 5, null, "1,1,1 chest");
        Files.createDirectories(folder.resolve("pack"));
        try (InputStream in = game.open(new ResourceLocation("pack:tower"), TemplateFiles.STRUCTURE)) {
            Files.copy(in, folder.resolve("pack/tower" + TemplateFiles.STRUCTURE));
        }
        Files.write(folder.resolve("pack/tower.structure.json"),
                "{\"format\": 1, \"packTemplate\": \"pack:tower\", \"chance\": 0.5, \"loot\": {\"all\": \"pack:gone\"}}".getBytes(StandardCharsets.UTF_8));
    }

    /** Looks into a world that has no loot table at all. */
    public static void withoutTables(ServerRunRules rules) {
        rules.check(table -> false);
    }

    public static DefinitionRegistry.Report silent() {
        return new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
            }

            @Override
            public void error(String message) {
            }
        };
    }
}
