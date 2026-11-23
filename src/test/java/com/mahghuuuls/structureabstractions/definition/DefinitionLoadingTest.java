package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;

class DefinitionLoadingTest {

    // Sidecar files.

    @Test
    void sidecarReadsEveryDeclaration() {
        List<String> problems = new ArrayList<>();
        Declarations d = SidecarReader.read(new StringReader("{\"ground_level\": 4,"
                + "\"structure_space\": [[[0,0,0],[8,7,8]]],"
                + "\"markers\": [{\"name\": \"loot\", \"pos\": [2,1,6], \"facing\": \"east\"}],"
                + "\"access\": [{\"route\": [[4,5,0],[4,6,2]], \"support\": [[[4,4,0],[4,4,2]]]}],"
                + "\"clear\": [[[0,5,0],[8,7,8]]], \"preserve\": [[[1,1,1],[1,1,1]]], \"terrain_change\": [[[0,0,0],[0,0,0]]]}"), problems);
        assertEquals(new ArrayList<String>(), problems);
        assertEquals(4, d.groundLevel());
        assertEquals(Box.between(0, 0, 0, 8, 7, 8), d.structureSpace().bounds());
        assertEquals("loot", d.markers().get(0).name());
        assertEquals(3, d.markers().get(0).facingIndex());
        assertEquals(Box.between(4, 5, 0, 4, 6, 2), d.access().get(0).route());
        assertEquals(Box.between(4, 4, 0, 4, 4, 2), d.access().get(0).support().bounds());
        assertEquals(1, d.clear().boxes().size());
        assertEquals(1, d.preserve().boxes().size());
        assertEquals(1, d.terrainChange().boxes().size());
    }

    @Test
    void sidecarReportsMistakes() {
        assertProblem("{\"markrs\": []}", "unknown key");
        assertProblem("{\"markers\": [{\"name\": \"loot\", \"pos\": [1,2], \"facing\": \"north\"}]}", "position");
        assertProblem("{\"markers\": [{\"name\": \"loot\", \"pos\": [1,2,3], \"facing\": \"up\"}]}", "facing");
        assertProblem("{\"clear\": [[[0,0,0]]]}", "two corner");
        assertProblem("{\"ground_level\": 1.5}", "whole number");
        assertProblem("[1, 2]", "JSON object");
        assertProblem("{ not json", "JSON");
        assertProblem("{\"markers\": [{\"name\": \"loot\", \"pos\": [1,2,3], \"colour\": 1}]}", "marker has unknown key");
        assertProblem("{\"markers\": [{\"pos\": [1,2,3]}]}", "non-empty \"name\"");
        assertProblem("{\"markers\": [{\"name\": 7, \"pos\": [1,2,3]}]}", "non-empty \"name\"");
        assertProblem("{\"markers\": [{\"name\": \"loot\", \"pos\": [1,2,3], \"facing\": 2}]}", "facing must be");
        assertProblem("{\"markers\": [5]}", "each marker must be an object");
        assertProblem("{\"markers\": {}}", "must be a list");
        assertProblem("{\"access\": [{\"support\": []}]}", "\"route\" box");
        assertProblem("{\"access\": [{\"route\": [[0,0,0],[1,1,1]], \"door\": 1}]}", "access entry has unknown key");
        assertProblem("{\"format\": 2}", "newer version");
        assertProblem("{\"format\": 0}", "1 or higher");
        assertProblem("{\"format\": \"one\"}", "\"format\" must be a whole number");
        assertProblem("{\"markers\": [{\"name\": \"loot\", \"pos\": [1,2.5,3]}]}", "position values must be whole numbers");
    }

    @Test
    void sidecarFormatOneIsAccepted() {
        List<String> problems = new ArrayList<>();
        SidecarReader.read(new StringReader("{\"format\": 1}"), problems);
        assertEquals(new ArrayList<String>(), problems);
    }

    private static void assertProblem(String json, String expected) {
        List<String> problems = new ArrayList<>();
        SidecarReader.read(new StringReader(json), problems);
        assertTrue(problems.stream().anyMatch(p -> p.contains(expected)), "expected a problem containing \"" + expected + "\" for " + json + " but got " + problems);
    }

    // Template files.

    @Test
    void readsATemplateWithItsSidecar() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:ruin", structure(9, 8, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 7, 8, 0}}));
        env.sidecar("test:ruin", "{\"ground_level\": 4, \"markers\": [{\"name\": \"loot\", \"pos\": [2,1,6], \"facing\": \"east\"}]}");
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:ruin"), env);
        assertEquals(new ArrayList<String>(), result.problems);
        assertNotNull(result.template);
        assertEquals(9, result.template.sizeX());
        assertEquals(2, result.template.blocks().size());
        assertEquals(4, result.template.declarations().groundLevel());
        assertEquals(VolumeSetOf(Box.between(0, 0, 0, 8, 7, 8)), result.template.structureSpace());
    }

    @Test
    void missingBlocksAreReportedNotTurnedIntoAir() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"missingmod:block"}, new int[][] {{1, 0, 1, 0}}));
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
        assertNull(result.template);
        assertTrue(result.problems.get(0).contains("missingmod:block"), result.problems.toString());
    }

    @Test
    void emptyOrMissingFilesAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        env.raw("assets/test/structures/empty.nbt", new byte[0]);
        assertNull(TemplateReader.load(new ResourceLocation("test:empty"), env).template);
        TemplateReader.Result missing = TemplateReader.load(new ResourceLocation("test:nothing"), env);
        assertTrue(missing.problems.get(0).contains("not found"), missing.problems.toString());
    }

    @Test
    void declarationsOutsideTheTemplateAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{1, 0, 1, 0}}));
        env.sidecar("test:a", "{\"markers\": [{\"name\": \"loot\", \"pos\": [5,0,0]}], \"clear\": [[[0,0,0],[2,1,2]]], \"ground_level\": 1}");
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
        assertNull(result.template);
        String all = String.join("\n", result.problems);
        assertTrue(all.contains("marker loot is outside"), all);
        assertTrue(all.contains("clear"), all);
        assertTrue(all.contains("ground_level"), all);
    }

    @Test
    void everyKindOfDeclarationMustBeInsideTheTemplate() {
        String[] sidecars = {
            "{\"structure_space\": [[[0,0,0],[3,0,2]]]}",
            "{\"preserve\": [[[0,0,0],[2,0,3]]]}",
            "{\"terrain_change\": [[[0,-1,0],[2,0,2]]]}",
            "{\"access\": [{\"route\": [[0,0,0],[2,1,2]]}]}",
            "{\"access\": [{\"route\": [[0,0,0],[1,0,1]], \"support\": [[[-1,0,0],[0,0,0]]]}]}",
            "{\"markers\": [{\"name\": \"a\", \"pos\": [0,0,0]}, {\"name\": \"a\", \"pos\": [1,0,1]}]}",
        };
        String[] expected = {"structure_space", "preserve", "terrain_change", "access route", "access support", "more than once"};
        for (int i = 0; i < sidecars.length; i++) {
            FakeEnvironment env = new FakeEnvironment();
            env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{1, 0, 1, 0}}));
            env.sidecar("test:a", sidecars[i]);
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
            String all = String.join("\n", result.problems);
            assertNull(result.template, sidecars[i]);
            assertTrue(all.contains(expected[i]), "expected " + expected[i] + " in " + all);
        }
    }

    @Test
    void aPreserveSpaceCannotHoldTemplateBlocksOrMeetAClearSpace() {
        String[] sidecars = {
            "{\"preserve\": [[[1,0,1],[1,0,1]]]}",
            "{\"preserve\": [[[0,0,0],[0,0,0]]], \"clear\": [[[0,0,0],[2,0,0]]]}",
            "{\"preserve\": [[[0,0,0],[0,0,0]]], \"clear\": [[[2,0,2],[2,0,2]]]}",
        };
        String[] expected = {"inside a preserve space", "meets a preserve space", null};
        // Captured air may lie in a preserve space: it is never written.
        FakeEnvironment airy = new FakeEnvironment();
        airy.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick", "minecraft:air"}, new int[][] {{1, 0, 1, 0}, {0, 0, 0, 1}}));
        airy.sidecar("test:a", "{\"preserve\": [[[0,0,0],[0,0,0]]]}");
        TemplateReader.Result kept = TemplateReader.load(new ResourceLocation("test:a"), airy);
        assertNotNull(kept.template, String.join("\n", kept.problems));
        for (int i = 0; i < sidecars.length; i++) {
            FakeEnvironment env = new FakeEnvironment();
            env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{1, 0, 1, 0}}));
            env.sidecar("test:a", sidecars[i]);
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
            String all = String.join("\n", result.problems);
            if (expected[i] == null) {
                assertNotNull(result.template, all);
            } else {
                assertNull(result.template, sidecars[i]);
                assertTrue(all.contains(expected[i]), "expected " + expected[i] + " in " + all);
            }
        }
    }

    @Test
    void validButEmptyStructureFilesAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:noblocks", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {}));
        TemplateReader.Result noBlocks = TemplateReader.load(new ResourceLocation("test:noblocks"), env);
        assertNull(noBlocks.template);
        assertTrue(noBlocks.problems.get(0).contains("has no blocks other than air"), noBlocks.problems.toString());

        NBTTagCompound noSize = structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        noSize.removeTag("size");
        env.template("test:nosize", noSize);
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:nosize"), env);
        assertNull(result.template);
        assertTrue(result.problems.get(0).contains("no valid size"), result.problems.toString());
    }

    @Test
    void filesWithoutADataVersionGetVanillasDefault() {
        FakeEnvironment env = new FakeEnvironment();
        NBTTagCompound old = structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        old.removeTag("DataVersion");
        env.template("test:old", old);
        TemplateReader.load(new ResourceLocation("test:old"), env);
        assertEquals(500, env.lastDataVersion);
        env.template("test:new", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        TemplateReader.load(new ResourceLocation("test:new"), env);
        assertEquals(1343, env.lastDataVersion);
    }

    @Test
    void structureBlocksAreNoted() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:structure_block"}, new int[][] {{0, 0, 0, 0}}));
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
        assertNotNull(result.template);
        assertTrue(result.notes.get(0).contains("structure_block"), result.notes.toString());
    }

    @Test
    void blocksOutsideTheSizeAndBadTileDataAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        NBTTagCompound nbt = structure(2, 1, 2, new String[] {"minecraft:stonebrick"}, new int[][] {{5, 0, 0, 0}});
        env.template("test:a", nbt);
        assertTrue(TemplateReader.load(new ResourceLocation("test:a"), env).problems.get(0).contains("outside its size"));

        NBTTagCompound withTile = structure(2, 1, 2, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        withTile.getTagList("blocks", 10).getCompoundTagAt(0).setTag("nbt", new NBTTagCompound());
        env.template("test:b", withTile);
        assertTrue(TemplateReader.load(new ResourceLocation("test:b"), env).problems.get(0).contains("unsupported block data"));
    }

    @Test
    void aContainerAtAMarkerMustBeEmpty() {
        String[] contents = {"{LootTable:\"minecraft:chests/simple_dungeon\"}", "{Items:[{Slot:0b,id:\"minecraft:coal\",Count:1b}]}", "{Items:[]}"};
        for (int i = 0; i < contents.length; i++) {
            FakeEnvironment env = new FakeEnvironment();
            NBTTagCompound nbt = structure(3, 1, 3, new String[] {"minecraft:stonebrick", "minecraft:chest"}, new int[][] {{0, 0, 0, 0}, {1, 0, 1, 1}});
            try {
                nbt.getTagList("blocks", 10).getCompoundTagAt(1).setTag("nbt", net.minecraft.nbt.JsonToNBT.getTagFromJson(contents[i]));
            } catch (net.minecraft.nbt.NBTException e) {
                throw new AssertionError(e);
            }
            env.template("test:a", nbt);
            env.sidecar("test:a", "{\"markers\": [{\"name\": \"loot\", \"pos\": [1,0,1]}]}");
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
            String all = String.join("\n", result.problems);
            if (i < 2) {
                assertNull(result.template, contents[i]);
                assertTrue(all.contains("container with content at marker loot"), all);
            } else {
                assertNotNull(result.template, "an empty chest at a marker is fine: " + all);
            }
        }
    }

    @Test
    void entranceRouteCellsOnlyTheWorldCanKeepOpenAreNoted() {
        // Route (0,1,0)-(2,1,0) over a floor at y 0; the block at (2,1,0) is the template's own.
        String[] sidecars = {
            "{\"access\": [{\"route\": [[0,1,0],[2,1,0]]}]}",
            "{\"access\": [{\"route\": [[0,1,0],[2,1,0]]}], \"clear\": [[[0,1,0],[1,1,0]]]}",
        };
        String[] expected = {"has 2 entrance route cell(s) outside its clear spaces and blocks", null};
        for (int i = 0; i < sidecars.length; i++) {
            FakeEnvironment env = new FakeEnvironment();
            env.template("test:a", structure(3, 2, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {1, 0, 0, 0}, {2, 0, 0, 0}, {2, 1, 0, 0}}));
            env.sidecar("test:a", sidecars[i]);
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
            assertNotNull(result.template, String.join("\n", result.problems));
            String notes = String.join("\n", result.notes);
            if (expected[i] == null) {
                assertFalse(notes.contains("entrance route cell"), notes);
            } else {
                assertTrue(notes.contains(expected[i]), notes);
            }
        }
    }

    @Test
    void templatesAreReadByTheirFullResourceLocation() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("moda:ruin", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        env.template("modb:ruin", structure(5, 1, 5, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        assertEquals(3, TemplateReader.load(new ResourceLocation("moda:ruin"), env).template.sizeX());
        assertEquals(5, TemplateReader.load(new ResourceLocation("modb:ruin"), env).template.sizeX());
    }

    // Registry.

    @Test
    void duplicateAndLateRegistrationsAreRefused() {
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:ruin", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        StructureTypeSpec first = StructureTypeSpec.builder().template(new ResourceLocation("test:ruin")).chance(0.5).build();
        registry.register(new ResourceLocation("test:ruin"), first);
        registry.register(new ResourceLocation("test:ruin"), StructureTypeSpec.builder().build());
        registry.closeAndLoad(env);
        registry.register(new ResourceLocation("test:late"), first);
        assertEquals(2, report.errors.size(), report.errors.toString());
        assertTrue(report.errors.get(0).contains("already registered"));
        assertTrue(report.errors.get(1).contains("after registration closed"));
        assertTrue(registry.get(new ResourceLocation("test:ruin")).enabled());
        assertTrue(registry.get(new ResourceLocation("test:ruin")).spec() == first);
        assertNull(registry.get(new ResourceLocation("test:late")));
    }

    @Test
    void anInvalidTypeIsDisabledAndTheOthersStillLoad() {
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:good", structure(9, 4, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        env.template("test:wide", structure(17, 1, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {16, 0, 8, 0}}));
        registry.register(new ResourceLocation("test:good"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(0.1).build());
        registry.register(new ResourceLocation("test:wide"), StructureTypeSpec.builder().template(new ResourceLocation("test:wide")).chance(0.1).build());
        registry.closeAndLoad(env);
        assertTrue(registry.get(new ResourceLocation("test:good")).enabled());
        StructureType wide = registry.get(new ResourceLocation("test:wide"));
        assertFalse(wide.enabled());
        assertTrue(wide.disabledReasons().get(0).contains("17 by 9"), wide.disabledReasons().toString());
        assertTrue(wide.templates().isEmpty());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:wide is disabled") && w.contains("16 by 16")), report.warns.toString());
        assertTrue(report.infos.get(0).contains("test:good (1 template)"), report.infos.toString());
    }

    @Test
    void sixteenColumnsFitAndSeventeenDoNot() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:long", structure(9, 1, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 0, 15, 0}}));
        env.template("test:toolong", structure(9, 1, 17, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 0, 16, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        registry.register(new ResourceLocation("test:long"), StructureTypeSpec.builder().template(new ResourceLocation("test:long")).chance(0.1)
                .rotations(net.minecraft.util.Rotation.NONE, net.minecraft.util.Rotation.COUNTERCLOCKWISE_90).build());
        registry.register(new ResourceLocation("test:toolong"), StructureTypeSpec.builder().template(new ResourceLocation("test:toolong")).chance(0.1).build());
        registry.closeAndLoad(env);
        StructureType type = registry.get(new ResourceLocation("test:long"));
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(2, type.rotations().size());
        assertTrue(type.rotations().contains(Rotation.CLOCKWISE_270));
        assertTrue(registry.get(new ResourceLocation("test:toolong")).disabledReasons().get(0).contains("9 by 17"));
    }

    @Test
    void shippedSpecDefaults() {
        StructureTypeSpec spec = StructureTypeSpec.builder().build();
        assertEquals(32, spec.spacing());
        assertEquals(2, spec.maxGroundVariation());
        assertEquals(4, spec.foundationDepth());
        assertEquals(java.util.EnumSet.allOf(net.minecraft.util.Rotation.class), spec.rotations());
        assertEquals(StructureTypeSpec.UNLIMITED, spec.occurrenceLimit());
        assertEquals(StructureTypeSpec.LimitScope.SAVE, spec.limitScope());
        assertEquals(StructureTypeSpec.BiomeCheck.FOOTPRINT, spec.biomeCheck());
        assertFalse(spec.hillsideExcavation());
        assertFalse(spec.allowWater());
        assertEquals(0.0, spec.chance());
        assertNull(spec.spacingGroup());
        assertTrue(spec.sharesColumnsWith().isEmpty());
        assertTrue(spec.allowedDimensions().isEmpty() && spec.allowedBiomes().isEmpty() && spec.allowedBiomeTypes().isEmpty());
        assertTrue(spec.deniedDimensions().isEmpty() && spec.deniedBiomes().isEmpty() && spec.deniedBiomeTypes().isEmpty());
        assertTrue(spec.markerHandlers().isEmpty() && spec.templates().isEmpty());
    }

    @Test
    void capturedAirDoesNotCountButMarkersDo() {
        FakeEnvironment env = new FakeEnvironment();
        // As a structure block saves it: every position listed, air included. Stone spans x 0..15;
        // column 16 is captured air.
        int[][] blocks = new int[17 * 9][];
        int n = 0;
        for (int x = 0; x < 17; x++) {
            for (int z = 0; z < 9; z++) {
                blocks[n++] = new int[] {x, 0, z, x == 16 ? 1 : 0};
            }
        }
        env.template("test:captured", structure(17, 1, 9, new String[] {"minecraft:stonebrick", "minecraft:air"}, blocks));
        env.template("test:marker", structure(17, 1, 9, new String[] {"minecraft:stonebrick", "minecraft:air"}, blocks));
        env.sidecar("test:marker", "{\"markers\": [{\"name\": \"loot\", \"pos\": [16,0,4]}]}");
        env.template("test:onlyair", structure(3, 1, 3, new String[] {"minecraft:air"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        for (String name : new String[] {"captured", "marker", "onlyair"}) {
            registry.register(new ResourceLocation("test", name), StructureTypeSpec.builder().template(new ResourceLocation("test", name)).chance(0.1).build());
        }
        registry.closeAndLoad(env);
        StructureType captured = registry.get(new ResourceLocation("test:captured"));
        assertTrue(captured.enabled(), captured.disabledReasons().toString());
        Template t = captured.templates().get(0);
        assertEquals(Box.between(0, 0, 0, 15, 0, 8), t.blockBounds());
        assertEquals(Box.between(0, 0, 0, 15, 0, 8), t.extent());
        assertEquals(17 * 9, t.blocks().size());
        assertEquals(9, t.blocks().stream().filter(TemplateBlock::air).count());
        assertTrue(registry.get(new ResourceLocation("test:marker")).disabledReasons().get(0).contains("17 by 9"));
        assertTrue(registry.get(new ResourceLocation("test:onlyair")).disabledReasons().get(0).contains("no blocks other than air"));
    }

    @Test
    void terrainChangeSpaceHoldsClearAndDeclaredChanges() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(5, 4, 5, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {4, 1, 4, 0}}));
        env.sidecar("test:a", "{\"clear\": [[[0,2,0],[4,3,4]]], \"terrain_change\": [[[0,0,0],[0,0,0]]]}");
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env);
        assertEquals(2, result.template.terrainChangeSpace().boxes().size());
        assertTrue(result.template.terrainChangeSpace().intersects(Box.between(2, 3, 2, 2, 3, 2)));
        assertEquals(Box.between(0, 0, 0, 4, 3, 4), result.template.extent());
        assertEquals(Box.between(0, 0, 0, 4, 1, 4), result.template.structureSpace().bounds());
    }

    @Test
    void sizeCountsOccupiedChangedAndProtectedSpaceNotTemplateAir() {
        FakeEnvironment env = new FakeEnvironment();
        // 17 wide with one column of air: blocks span x 0..15, so the structure fits.
        env.template("test:margin", structure(17, 1, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 0, 8, 0}}));
        // Same template, but its entrance route reaches into the air column: 17 wide.
        env.template("test:route", structure(17, 2, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 0, 8, 0}}));
        env.sidecar("test:route", "{\"access\": [{\"route\": [[16,1,4],[16,1,4]]}]}");
        // A clear space reaching into the air column also counts.
        env.template("test:clear", structure(17, 2, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 0, 8, 0}}));
        env.sidecar("test:clear", "{\"clear\": [[[0,1,0],[16,1,8]]]}");
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        for (String name : new String[] {"margin", "route", "clear"}) {
            registry.register(new ResourceLocation("test", name), StructureTypeSpec.builder().template(new ResourceLocation("test", name)).chance(0.1).build());
        }
        registry.closeAndLoad(env);
        assertTrue(registry.get(new ResourceLocation("test:margin")).enabled(), registry.get(new ResourceLocation("test:margin")).disabledReasons().toString());
        assertTrue(registry.get(new ResourceLocation("test:route")).disabledReasons().get(0).contains("17 by 9"));
        assertTrue(registry.get(new ResourceLocation("test:clear")).disabledReasons().get(0).contains("17 by 9"));
        Template margin = registry.get(new ResourceLocation("test:margin")).templates().get(0);
        assertEquals(Box.between(0, 0, 0, 15, 0, 8), margin.extent());
        assertEquals(Box.between(0, 0, 0, 15, 0, 8), margin.structureSpace().bounds());
    }

    @Test
    void chanceZeroIsReportedAsInformation() {
        RecordingReport report = new RecordingReport();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(report);
        registry.register(new ResourceLocation("test:a"), StructureTypeSpec.builder().template(new ResourceLocation("test:a")).build());
        registry.closeAndLoad(env);
        assertTrue(registry.get(new ResourceLocation("test:a")).enabled());
        assertTrue(report.infos.stream().anyMatch(w -> w.contains("chance 0")), report.infos.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("chance 0")), report.warns.toString());
    }

    @Test
    void anUnexpectedFailureDisablesOnlyThatType() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:good", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        env.template("test:boom", structure(3, 1, 3, new String[] {"boom:block"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        registry.register(new ResourceLocation("test:boom"), StructureTypeSpec.builder().template(new ResourceLocation("test:boom")).chance(0.1).build());
        registry.register(new ResourceLocation("test:good"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(0.1).build());
        registry.closeAndLoad(env);
        assertTrue(registry.get(new ResourceLocation("test:boom")).disabledReasons().get(0).startsWith("loading failed"));
        assertTrue(registry.get(new ResourceLocation("test:good")).enabled());
    }

    @Test
    void specValuesAreChecked() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        registry.register(new ResourceLocation("test:a"), StructureTypeSpec.builder().template(new ResourceLocation("test:a"))
                .chance(1.5).spacing(-1).occurrenceLimit(-2, StructureTypeSpec.LimitScope.SAVE).maxGroundVariation(-1).foundationDepth(-1).rotations().build());
        registry.register(new ResourceLocation("test:none"), StructureTypeSpec.builder().chance(0.1).build());
        registry.register(new ResourceLocation("test:nulls"), StructureTypeSpec.builder().template(new ResourceLocation("test:a")).chance(0.1)
                .biomeCheck(null).occurrenceLimit(0, null).onMarker("loot", null).build());
        registry.closeAndLoad(env);
        String nulls = String.join("\n", registry.get(new ResourceLocation("test:nulls")).disabledReasons());
        for (String expected : new String[] {"limit scope is missing", "biome check scope is missing", "marker loot has no handler"}) {
            assertTrue(nulls.contains(expected), "missing " + expected + " in " + nulls);
        }
        List<String> reasons = registry.get(new ResourceLocation("test:a")).disabledReasons();
        String all = String.join("\n", reasons);
        for (String expected : new String[] {"chance", "spacing", "occurrence limit", "ground-height", "foundation", "no rotation"}) {
            assertTrue(all.contains(expected), "missing " + expected + " in " + all);
        }
        assertTrue(registry.get(new ResourceLocation("test:none")).disabledReasons().contains("no template given"));
    }

    @Test
    void unknownBiomeNamesAndUnusedMarkersAreWarnedNotDisabled() {
        RecordingReport report = new RecordingReport();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        env.sidecar("test:a", "{\"markers\": [{\"name\": \"loot\", \"pos\": [1,0,1]}]}");
        DefinitionRegistry registry = new DefinitionRegistry(report);
        registry.register(new ResourceLocation("test:a"), StructureTypeSpec.builder().template(new ResourceLocation("test:a")).chance(0.1)
                .allowBiomes(new ResourceLocation("nomod:biome")).allowBiomeTypes("NOT_A_TYPE")
                .onMarker("spawner", c -> { }).build());
        registry.closeAndLoad(env);
        assertTrue(registry.get(new ResourceLocation("test:a")).enabled());
        String all = String.join("\n", report.warns);
        assertTrue(all.contains("nomod:biome"), all);
        assertTrue(all.contains("NOT_A_TYPE"), all);
        assertTrue(all.contains("marker loot but no handler"), all);
        assertTrue(all.contains("handler for marker spawner"), all);
    }

    @Test
    void rotationNamesMapBothWays() {
        for (net.minecraft.util.Rotation r : net.minecraft.util.Rotation.values()) {
            assertEquals(r, Rotations.toMinecraft(Rotations.fromMinecraft(r)));
        }
        assertEquals(Rotation.CLOCKWISE_270, Rotations.fromMinecraft(net.minecraft.util.Rotation.COUNTERCLOCKWISE_90));
        assertEquals(Rotation.CLOCKWISE_90, Rotations.fromMinecraft(net.minecraft.util.Rotation.CLOCKWISE_90));
    }

    // Helpers.

    private static com.mahghuuuls.structureabstractions.geometry.VolumeSet VolumeSetOf(Box box) {
        return com.mahghuuuls.structureabstractions.geometry.VolumeSet.of(box);
    }

    /** blocks: {x, y, z, palette index}. */
    private static NBTTagCompound structure(int sx, int sy, int sz, String[] palette, int[][] blocks) {
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setInteger("DataVersion", 1343);
        nbt.setTag("size", ints(sx, sy, sz));
        NBTTagList pal = new NBTTagList();
        for (String name : palette) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setTag("Name", new NBTTagString(name));
            pal.appendTag(entry);
        }
        nbt.setTag("palette", pal);
        NBTTagList list = new NBTTagList();
        for (int[] b : blocks) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setTag("pos", ints(b[0], b[1], b[2]));
            entry.setInteger("state", b[3]);
            list.appendTag(entry);
        }
        nbt.setTag("blocks", list);
        nbt.setTag("entities", new NBTTagList());
        return nbt;
    }

    private static NBTTagList ints(int... values) {
        NBTTagList list = new NBTTagList();
        for (int v : values) {
            list.appendTag(new NBTTagInt(v));
        }
        return list;
    }

    private static final class RecordingReport implements DefinitionRegistry.Report {
        final List<String> infos = new ArrayList<>();
        final List<String> warns = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        @Override
        public void info(String message) {
            infos.add(message);
        }

        @Override
        public void warn(String message) {
            warns.add(message);
        }

        @Override
        public void error(String message) {
            errors.add(message);
        }
    }

    /** Files in memory; known blocks are those named "minecraft:..."; no block keeps tile data. */
    private static final class FakeEnvironment implements DefinitionEnvironment {
        private final Map<String, byte[]> files = new HashMap<>();
        int lastDataVersion = -1;

        void template(String id, NBTTagCompound nbt) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                CompressedStreamTools.writeCompressed(nbt, out);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            files.put(TemplateReader.templatePath(new ResourceLocation(id)), out.toByteArray());
        }

        void sidecar(String id, String json) {
            files.put(TemplateReader.sidecarPath(new ResourceLocation(id)), json.getBytes(StandardCharsets.UTF_8));
        }

        void raw(String path, byte[] bytes) {
            files.put(path, bytes);
        }

        @Override
        public InputStream open(String resourcePath) {
            byte[] bytes = files.get(resourcePath);
            return bytes == null ? null : new ByteArrayInputStream(bytes);
        }

        @Override
        public NBTTagCompound updateStructureNbt(NBTTagCompound nbt) {
            lastDataVersion = nbt.hasKey("DataVersion") ? nbt.getInteger("DataVersion") : -1;
            return nbt;
        }

        @Override
        public IBlockState resolveBlock(String name, Map<String, String> properties) {
            if (name.startsWith("boom:")) {
                throw new IllegalStateException("a broken block from another mod");
            }
            if (!name.startsWith("minecraft:")) {
                return null;
            }
            return (IBlockState) Proxy.newProxyInstance(IBlockState.class.getClassLoader(), new Class<?>[] {IBlockState.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "toString":
                                return name;
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            default:
                                throw new UnsupportedOperationException(method.getName());
                        }
                    });
        }

        @Override
        public boolean isAir(IBlockState state) {
            return state.toString().equals("minecraft:air");
        }

        @Override
        public boolean hasTileEntity(IBlockState state) {
            return state.toString().equals("minecraft:chest");
        }

        @Override
        public boolean biomeExists(ResourceLocation biome) {
            return biome.getNamespace().equals("minecraft");
        }

        @Override
        public boolean biomeTypeExists(String typeName) {
            return typeName.equals("PLAINS");
        }
    }
}
