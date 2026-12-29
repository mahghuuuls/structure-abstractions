package com.mahghuuuls.structureabstractions.generation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;

import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateFiles;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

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

    /** Looks into a world that has every loot table. */
    public static void withTables(ServerRunRules rules) {
        rules.check(table -> true);
    }

    /** A tower that is being built, at 0 60 0. */
    public static Placement unfinished(DefinitionRegistry registry) {
        Template template = registry.get(new ResourceLocation("pack:tower")).templates().get(0);
        PlacementLedger ledger = new PlacementLedger(0, new PlacementLedger.IdSource() {
            @Override
            public long next() {
                return 1;
            }

            @Override
            public void keepAbove(long usedId) {
            }
        }, () -> { });
        ResourceLocation tower = new ResourceLocation("pack:tower");
        Candidate c = new Candidate(tower, tower, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 5, 6, 5)), VolumeSet.empty(), new ArrayList<Box>(),
                VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED);
        Placement p = ledger.reserve(c.withAssembly(template.assembly()).withBuildRecord(VolumeSet.empty(), template.identity())).placement();
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, null);
        return p;
    }

    public static World world() {
        return new SmallWorld();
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
