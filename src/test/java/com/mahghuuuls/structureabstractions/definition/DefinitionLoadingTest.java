package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.generation.ServerRunRules;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.api.TypeStatus;
import com.mahghuuuls.structureabstractions.generation.RequestService;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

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
        assertProblem("{\"format\": 4}", "newer version");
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
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:ruin"), env, env);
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
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
        assertNull(result.template);
        assertTrue(result.problems.get(0).contains("missingmod:block"), result.problems.toString());
    }

    @Test
    void emptyOrMissingFilesAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        env.raw("assets/test/structures/empty.nbt", new byte[0]);
        assertNull(TemplateReader.load(new ResourceLocation("test:empty"), env, env).template);
        TemplateReader.Result missing = TemplateReader.load(new ResourceLocation("test:nothing"), env, env);
        assertTrue(missing.problems.get(0).contains("not found"), missing.problems.toString());
    }

    @Test
    void declarationsOutsideTheTemplateAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{1, 0, 1, 0}}));
        env.sidecar("test:a", "{\"markers\": [{\"name\": \"loot\", \"pos\": [5,0,0]}], \"clear\": [[[0,0,0],[2,1,2]]], \"ground_level\": 1}");
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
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
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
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
        TemplateReader.Result kept = TemplateReader.load(new ResourceLocation("test:a"), airy, airy);
        assertNotNull(kept.template, String.join("\n", kept.problems));
        for (int i = 0; i < sidecars.length; i++) {
            FakeEnvironment env = new FakeEnvironment();
            env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{1, 0, 1, 0}}));
            env.sidecar("test:a", sidecars[i]);
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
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
        TemplateReader.Result noBlocks = TemplateReader.load(new ResourceLocation("test:noblocks"), env, env);
        assertNull(noBlocks.template);
        assertTrue(noBlocks.problems.get(0).contains("has no blocks other than air"), noBlocks.problems.toString());

        NBTTagCompound noSize = structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        noSize.removeTag("size");
        env.template("test:nosize", noSize);
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:nosize"), env, env);
        assertNull(result.template);
        assertTrue(result.problems.get(0).contains("no valid size"), result.problems.toString());
    }

    @Test
    void filesWithoutADataVersionGetVanillasDefault() {
        FakeEnvironment env = new FakeEnvironment();
        NBTTagCompound old = structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        old.removeTag("DataVersion");
        env.template("test:old", old);
        TemplateReader.load(new ResourceLocation("test:old"), env, env);
        assertEquals(500, env.lastDataVersion);
        env.template("test:new", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        TemplateReader.load(new ResourceLocation("test:new"), env, env);
        assertEquals(1343, env.lastDataVersion);
    }

    @Test
    void structureBlocksAreNoted() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:structure_block"}, new int[][] {{0, 0, 0, 0}}));
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
        assertNotNull(result.template);
        assertTrue(result.notes.get(0).contains("structure_block"), result.notes.toString());
    }

    @Test
    void blocksOutsideTheSizeAndBadTileDataAreReported() {
        FakeEnvironment env = new FakeEnvironment();
        NBTTagCompound nbt = structure(2, 1, 2, new String[] {"minecraft:stonebrick"}, new int[][] {{5, 0, 0, 0}});
        env.template("test:a", nbt);
        assertTrue(TemplateReader.load(new ResourceLocation("test:a"), env, env).problems.get(0).contains("outside its size"));

        NBTTagCompound withTile = structure(2, 1, 2, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}});
        withTile.getTagList("blocks", 10).getCompoundTagAt(0).setTag("nbt", new NBTTagCompound());
        env.template("test:b", withTile);
        assertTrue(TemplateReader.load(new ResourceLocation("test:b"), env, env).problems.get(0).contains("unsupported block data"));
    }

    @Test
    void aContainerAtAMarkerMustBeEmpty() {
        String coal = "[{Slot:0b,id:\"minecraft:coal\",Count:1b}]";
        String[] contents = {"{LootTable:\"minecraft:chests/simple_dungeon\"}", "{Items:" + coal + "}",
            "{id:\"colossalchests:colossal_chest\",items:" + coal + "}", "{id:\"colossalchests:uncolossal_chest\",items:" + coal + "}",
            "{id:\"colossalchests:colossal_chest\",items:[],lastValidInventory:{items:" + coal + "}}",
            "{Items:[]}", "{id:\"colossalchests:colossal_chest\",items:[],lastValidInventory:{items:[]}}",
            "{id:\"othermod:sorter\",items:" + coal + "}", "{id:\"storagenetwork:tilerequest\",matrix:" + coal + "}"};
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
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
            String all = String.join("\n", result.problems);
            if (i < 5) {
                assertNull(result.template, contents[i]);
                assertTrue(all.contains("container with content at marker loot"), all);
            } else {
                assertNotNull(result.template, "no content that the library knows: " + all);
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
            TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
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
        assertEquals(3, TemplateReader.load(new ResourceLocation("moda:ruin"), env, env).template.sizeX());
        assertEquals(5, TemplateReader.load(new ResourceLocation("modb:ruin"), env, env).template.sizeX());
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
        registry.closeAndLoad(env, env, NO_PACK);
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
        env.template("test:wide", structure(129, 1, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {128, 0, 8, 0}}));
        registry.register(new ResourceLocation("test:good"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(0.1).build());
        registry.register(new ResourceLocation("test:wide"), StructureTypeSpec.builder().template(new ResourceLocation("test:wide")).chance(0.1).build());
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:good")).enabled());
        StructureType wide = registry.get(new ResourceLocation("test:wide"));
        assertFalse(wide.enabled());
        assertTrue(wide.disabledReasons().get(0).contains("129 by 9"), wide.disabledReasons().toString());
        assertTrue(wide.templates().isEmpty());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:wide is disabled") && w.contains("128 by 128")), report.warns.toString());
        assertTrue(report.infos.get(0).contains("test:good (1 template)"), report.infos.toString());
    }

    @Test
    void aSideOf128ColumnsFitsAndOneOf129DoesNot() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:long", structure(9, 1, 128, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 0, 127, 0}}));
        env.template("test:toolong", structure(9, 1, 129, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 0, 128, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        registry.register(new ResourceLocation("test:long"), StructureTypeSpec.builder().template(new ResourceLocation("test:long")).chance(0.1)
                .rotations(net.minecraft.util.Rotation.NONE, net.minecraft.util.Rotation.COUNTERCLOCKWISE_90).build());
        registry.register(new ResourceLocation("test:toolong"), StructureTypeSpec.builder().template(new ResourceLocation("test:toolong")).chance(0.1).build());
        registry.closeAndLoad(env, env, NO_PACK);
        StructureType type = registry.get(new ResourceLocation("test:long"));
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(2, type.rotations().size());
        assertTrue(type.rotations().contains(Rotation.CLOCKWISE_270));
        assertTrue(registry.get(new ResourceLocation("test:toolong")).disabledReasons().get(0).contains("9 by 129"));
        assertTrue(type.large() && type.builtInParts());
        assertEquals(128, type.largestSide());
        assertEquals(128, registry.widestLand(), "a type that is disabled does not count");
    }

    @Test
    void aSlopeCountsForTheLargestSizeAndNeedsUnevenGround() {
        FakeEnvironment env = new FakeEnvironment();
        for (int side : new int[] {114, 115, 9}) {
            env.template("test:side" + side, structure(9, 1, side, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {8, 0, side - 1, 0}}));
        }
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.BiFunction<String, Integer, StructureTypeSpec.Builder> slope = (name, variation) -> StructureTypeSpec.builder()
                .template(new ResourceLocation("test:" + name)).chance(0.1).maxGroundVariation(variation).softSlope();
        registry.register(new ResourceLocation("test:fits"), slope.apply("side114", 8).build());
        registry.register(new ResourceLocation("test:narrow"), slope.apply("side115", 7).build());
        registry.register(new ResourceLocation("test:wide"), slope.apply("side115", 8).build());
        registry.register(new ResourceLocation("test:flat"), slope.apply("side9", 1).build());
        registry.register(new ResourceLocation("test:deep"), slope.apply("side9", 5).underground(6, 40).build());
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:fits")).enabled(), registry.get(new ResourceLocation("test:fits")).disabledReasons().toString());
        assertTrue(registry.get(new ResourceLocation("test:narrow")).enabled());
        assertEquals(128, registry.widestLand(), "the land for the slope is read too");
        StructureType wide = registry.get(new ResourceLocation("test:wide"));
        assertFalse(wide.enabled());
        assertTrue(wide.disabledReasons().get(0).contains("around it 129"), wide.disabledReasons().toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:flat allows a ground variation of 1, so its soft slope has no effect")), report.warns.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:deep is underground, so its soft slope setting has no effect")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:fits") || w.contains("test:narrow")), report.warns.toString());
    }

    @Test
    void shippedSpecDefaults() {
        StructureTypeSpec spec = StructureTypeSpec.builder().build();
        assertEquals(32, spec.spacing());
        assertEquals(2, spec.maxGroundVariation());
        assertEquals(4, spec.foundationDepth());
        assertFalse(spec.maxGroundVariationSet() || spec.foundationDepthSet(), "the defaults follow the type's size until the author sets them");
        assertEquals(StructureTypeSpec.PlacementMode.SURFACE, spec.placementMode());
        assertEquals(1, spec.undergroundShell());
        assertEquals(4, spec.undergroundCover());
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
        // As a structure block saves it: every position listed, air included. Stone spans x 0..127;
        // column 128 is captured air.
        int[][] blocks = new int[129 * 9][];
        int n = 0;
        for (int x = 0; x < 129; x++) {
            for (int z = 0; z < 9; z++) {
                blocks[n++] = new int[] {x, 0, z, x == 128 ? 1 : 0};
            }
        }
        env.template("test:captured", structure(129, 1, 9, new String[] {"minecraft:stonebrick", "minecraft:air"}, blocks));
        env.template("test:marker", structure(129, 1, 9, new String[] {"minecraft:stonebrick", "minecraft:air"}, blocks));
        env.sidecar("test:marker", "{\"markers\": [{\"name\": \"loot\", \"pos\": [128,0,4]}]}");
        env.template("test:onlyair", structure(3, 1, 3, new String[] {"minecraft:air"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        for (String name : new String[] {"captured", "marker", "onlyair"}) {
            registry.register(new ResourceLocation("test", name), StructureTypeSpec.builder().template(new ResourceLocation("test", name)).chance(0.1).build());
        }
        registry.closeAndLoad(env, env, NO_PACK);
        StructureType captured = registry.get(new ResourceLocation("test:captured"));
        assertTrue(captured.enabled(), captured.disabledReasons().toString());
        Template t = captured.templates().get(0);
        assertEquals(Box.between(0, 0, 0, 127, 0, 8), t.blockBounds());
        assertEquals(Box.between(0, 0, 0, 127, 0, 8), t.extent());
        assertEquals(129 * 9, t.blocks().size());
        assertEquals(9, com.google.common.collect.Lists.newArrayList(t.blocks()).stream().filter(TemplateBlock::air).count());
        assertTrue(registry.get(new ResourceLocation("test:marker")).disabledReasons().get(0).contains("129 by 9"));
        assertTrue(registry.get(new ResourceLocation("test:onlyair")).disabledReasons().get(0).contains("no blocks other than air"));
    }

    @Test
    void terrainChangeSpaceHoldsClearAndDeclaredChanges() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(5, 4, 5, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {4, 1, 4, 0}}));
        env.sidecar("test:a", "{\"clear\": [[[0,2,0],[4,3,4]]], \"terrain_change\": [[[0,0,0],[0,0,0]]]}");
        TemplateReader.Result result = TemplateReader.load(new ResourceLocation("test:a"), env, env);
        assertEquals(2, result.template.terrainChangeSpace().boxes().size());
        assertTrue(result.template.terrainChangeSpace().intersects(Box.between(2, 3, 2, 2, 3, 2)));
        assertEquals(Box.between(0, 0, 0, 4, 3, 4), result.template.extent());
        assertEquals(Box.between(0, 0, 0, 4, 1, 4), result.template.structureSpace().bounds());
    }

    @Test
    void sizeCountsOccupiedChangedAndProtectedSpaceNotTemplateAir() {
        FakeEnvironment env = new FakeEnvironment();
        // 129 wide with one column of air: blocks span x 0..127, so the structure fits.
        env.template("test:margin", structure(129, 1, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {127, 0, 8, 0}}));
        // Same template, but its entrance route reaches into the air column: 129 wide.
        env.template("test:route", structure(129, 2, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {127, 0, 8, 0}}));
        env.sidecar("test:route", "{\"access\": [{\"route\": [[128,1,4],[128,1,4]]}]}");
        // A clear space reaching into the air column also counts.
        env.template("test:clear", structure(129, 2, 9, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {127, 0, 8, 0}}));
        env.sidecar("test:clear", "{\"clear\": [[[0,1,0],[128,1,8]]]}");
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        for (String name : new String[] {"margin", "route", "clear"}) {
            registry.register(new ResourceLocation("test", name), StructureTypeSpec.builder().template(new ResourceLocation("test", name)).chance(0.1).build());
        }
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:margin")).enabled(), registry.get(new ResourceLocation("test:margin")).disabledReasons().toString());
        assertTrue(registry.get(new ResourceLocation("test:route")).disabledReasons().get(0).contains("129 by 9"));
        assertTrue(registry.get(new ResourceLocation("test:clear")).disabledReasons().get(0).contains("129 by 9"));
        Template margin = registry.get(new ResourceLocation("test:margin")).templates().get(0);
        assertEquals(Box.between(0, 0, 0, 127, 0, 8), margin.extent());
        assertEquals(Box.between(0, 0, 0, 127, 0, 8), margin.structureSpace().bounds());
    }

    @Test
    void theTerrainDefaultsFollowTheLargerSide() {
        FakeEnvironment env = new FakeEnvironment();
        int[][] sides = {{16, 9}, {17, 5}, {9, 32}, {33, 33}, {64, 64}, {65, 9}, {128, 128}};
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        for (int[] side : sides) {
            String name = "test:s" + side[0] + "x" + side[1];
            env.template(name, structure(side[0], 1, side[1], new String[] {"minecraft:stonebrick"},
                    new int[][] {{0, 0, 0, 0}, {side[0] - 1, 0, side[1] - 1, 0}}));
            registry.register(new ResourceLocation(name), StructureTypeSpec.builder().template(new ResourceLocation(name)).chance(0.1).build());
        }
        env.template("test:set", structure(64, 1, 64, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {63, 0, 63, 0}}));
        registry.register(new ResourceLocation("test:set"), StructureTypeSpec.builder().template(new ResourceLocation("test:set")).chance(0.1)
                .maxGroundVariation(1).foundationDepth(0).build());
        registry.closeAndLoad(env, env, NO_PACK);
        int[][] expected = {{2, 4}, {4, 6}, {4, 6}, {6, 8}, {6, 8}, {8, 10}, {8, 10}};
        for (int i = 0; i < sides.length; i++) {
            StructureType t = registry.get(new ResourceLocation("test:s" + sides[i][0] + "x" + sides[i][1]));
            assertTrue(t.enabled(), t.disabledReasons().toString());
            assertEquals(expected[i][0], t.maxGroundVariation(), t.id().toString());
            assertEquals(expected[i][1], t.foundationDepth(), t.id().toString());
            assertEquals(i > 0, t.large(), t.id() + " is built in parts only when wider than a population area");
        }
        StructureType set = registry.get(new ResourceLocation("test:set"));
        assertEquals(1, set.maxGroundVariation(), "an author's value is kept");
        assertEquals(0, set.foundationDepth());
    }

    @Test
    void undergroundTypesAreCheckedAgainstTheirRange() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:crypt", structure(16, 8, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 0}}));
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        ResourceLocation crypt = new ResourceLocation("test:crypt");
        registry.register(new ResourceLocation("test:ok"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(10, 40).build());
        registry.register(new ResourceLocation("test:exact"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(5, 12).build());
        registry.register(new ResourceLocation("test:short"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(5, 11).build());
        registry.register(new ResourceLocation("test:shellsurface"), StructureTypeSpec.builder().template(crypt).chance(0.1).undergroundShell(2).build());
        registry.register(new ResourceLocation("test:low"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(4, 11).build());
        registry.register(new ResourceLocation("test:empty"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(40, 10).build());
        registry.register(new ResourceLocation("test:negative"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(10, 40)
                .undergroundShell(-1).undergroundCover(-2).build());
        registry.register(new ResourceLocation("test:top"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(200, 254).build());
        registry.register(new ResourceLocation("test:unused"), StructureTypeSpec.builder().template(crypt).chance(0.1).underground(10, 40)
                .maxGroundVariation(3).allowWater(true).build());
        registry.closeAndLoad(env, env, NO_PACK);
        StructureType ok = registry.get(new ResourceLocation("test:ok"));
        assertTrue(ok.enabled(), ok.disabledReasons().toString());
        assertTrue(ok.spec().placementMode() == StructureTypeSpec.PlacementMode.UNDERGROUND && ok.builtInParts() && !ok.large(), "an underground type is built in parts at any size");
        assertEquals(10, ok.spec().undergroundMinY());
        assertEquals(40, ok.spec().undergroundMaxY());
        assertTrue(registry.get(new ResourceLocation("test:exact")).enabled(), "8 high from y 5 up to y 12: one height fits");
        assertTrue(registry.get(new ResourceLocation("test:short")).disabledReasons().get(0).contains("does not fit underground range y 5 to 11"),
                registry.get(new ResourceLocation("test:short")).disabledReasons().toString());
        assertEquals(Collections.singletonList("underground range y 4 to 11 starts below y 5"),
                registry.get(new ResourceLocation("test:low")).disabledReasons(), "a range below y 5 is refused, not moved up");
        assertTrue(registry.get(new ResourceLocation("test:empty")).disabledReasons().get(0).contains("y 40 to 10 is empty"));
        assertEquals(2, registry.get(new ResourceLocation("test:negative")).disabledReasons().size());
        assertTrue(registry.get(new ResourceLocation("test:top")).disabledReasons().get(0).contains("above the world's top"));
        assertTrue(registry.get(new ResourceLocation("test:unused")).enabled());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is underground, so its ground variation, water setting(s) have no effect")),
                report.warns.toString());
        assertTrue(registry.get(new ResourceLocation("test:shellsurface")).enabled());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:shellsurface is on the ground surface, so its undergroundShell and undergroundCover")),
                report.warns.toString());
    }

    @Test
    void skyTypesAreCheckedAgainstTheirRange() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:isle", structure(16, 8, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 0}}));
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        ResourceLocation isle = new ResourceLocation("test:isle");
        registry.register(new ResourceLocation("test:ok"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(120, 200).build());
        registry.register(new ResourceLocation("test:exact"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(248, 255).build());
        registry.register(new ResourceLocation("test:top"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(249, 255).build());
        registry.register(new ResourceLocation("test:negative"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(-1, 200).build());
        registry.register(new ResourceLocation("test:above"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(120, 256).build());
        registry.register(new ResourceLocation("test:empty"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(200, 120).build());
        registry.register(new ResourceLocation("test:touching"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(120, 200)
                .skyFreeDistance(0).build());
        registry.register(new ResourceLocation("test:unused"), StructureTypeSpec.builder().template(isle).chance(0.1).sky(120, 200)
                .foundationDepth(3).hillsideExcavation(true).undergroundCover(9).build());
        registry.register(new ResourceLocation("test:ground"), StructureTypeSpec.builder().template(isle).chance(0.1).skyFreeDistance(9).build());
        registry.closeAndLoad(env, env, NO_PACK);
        StructureType ok = registry.get(new ResourceLocation("test:ok"));
        assertTrue(ok.enabled(), ok.disabledReasons().toString());
        assertTrue(ok.spec().placementMode() == StructureTypeSpec.PlacementMode.SKY && ok.builtInParts() && !ok.large(),
                "a sky type is built in parts at any size");
        assertEquals(32, ok.spec().skyFreeDistance());
        assertTrue(registry.get(new ResourceLocation("test:exact")).enabled(), "8 high from y 248 up to y 255: one height fits");
        assertTrue(registry.get(new ResourceLocation("test:top")).disabledReasons().get(0).contains("reaches above the world's top, y 255"),
                registry.get(new ResourceLocation("test:top")).disabledReasons().toString());
        assertEquals(Collections.singletonList("sky range y -1 to 200 is not inside the world, y 0 to 255"),
                registry.get(new ResourceLocation("test:negative")).disabledReasons());
        assertEquals(Collections.singletonList("sky range y 120 to 256 is not inside the world, y 0 to 255"),
                registry.get(new ResourceLocation("test:above")).disabledReasons());
        assertEquals(Collections.singletonList("sky range y 200 to 120 is empty; the first number must not be higher than the second"), registry.get(new ResourceLocation("test:empty")).disabledReasons());
        assertEquals(Collections.singletonList("skyFreeDistance 0 is less than 1"),
                registry.get(new ResourceLocation("test:touching")).disabledReasons());
        assertTrue(registry.get(new ResourceLocation("test:unused")).enabled());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains(
                "test:unused is in the sky, so its foundation depth, hillside excavation setting(s) have no effect")), report.warns.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is in the sky, so its undergroundShell and undergroundCover")),
                report.warns.toString());
        assertTrue(registry.get(new ResourceLocation("test:ground")).enabled());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:ground is on the ground surface, so its skyFreeDistance")),
                report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:ok")), "nothing to say about a plain sky type");
    }

    @Test
    void ceilingTypesAreCheckedAgainstTheirRangeAndTheirHighestLayer() {
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:nest", structure(16, 8, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 0}}));
        env.template("test:loose", structure(16, 8, 16, new String[] {"minecraft:stonebrick", "minecraft:air"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 1}}));
        env.sidecar("test:loose", "{\"structure_space\": [[[0,0,0],[15,7,15]]]}");
        for (String more : new String[] {"beside", "cleared", "inside"}) {
            env.template("test:" + more, structure(16, 9, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 0}, {3, 7, 3, 0}}));
        }
        env.sidecar("test:beside", "{\"structure_space\": [[[0,0,0],[15,7,14]]]}");
        env.sidecar("test:cleared", "{\"clear\": [[[3,8,3],[3,8,3]]]}");
        env.sidecar("test:inside", "{\"clear\": [[[4,1,4],[6,7,6]]]}");
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.Function<String, ResourceLocation> id = name -> new ResourceLocation("test:" + name);
        java.util.function.BiConsumer<String, StructureTypeSpec.Builder> add = (name, spec) -> registry.register(id.apply(name),
                spec.template(id.apply(java.util.Arrays.asList("loose", "beside", "cleared", "inside").contains(name) ? name : "nest")).chance(0.1).build());
        add.accept("ok", StructureTypeSpec.builder().ceiling(32, 120));
        add.accept("exact", StructureTypeSpec.builder().ceiling(32, 39));
        add.accept("low", StructureTypeSpec.builder().ceiling(32, 38));
        add.accept("empty", StructureTypeSpec.builder().ceiling(50, 40));
        add.accept("negative", StructureTypeSpec.builder().ceiling(-1, 40));
        add.accept("above", StructureTypeSpec.builder().ceiling(32, 256));
        add.accept("touching", StructureTypeSpec.builder().ceiling(32, 120).ceilingFreeDistance(0));
        for (String more : new String[] {"loose", "beside", "cleared", "inside"}) {
            add.accept(more, StructureTypeSpec.builder().ceiling(32, 120));
        }
        add.accept("ground", StructureTypeSpec.builder().ceilingFreeDistance(9));
        registry.closeAndLoad(env, env, NO_PACK);
        StructureType ok = registry.get(id.apply("ok"));
        assertTrue(ok.enabled(), ok.disabledReasons().toString());
        assertTrue(ok.builtInParts(), "built in parts at any size");
        assertEquals(4, ok.spec().ceilingFreeDistance());
        assertTrue(registry.get(id.apply("exact")).enabled(), "8 high from y 32 to y 39: one height fits");
        assertTrue(registry.get(id.apply("inside")).enabled(), "a clear space up to the highest layer");
        String[][] refused = {{"low", "is 8 blocks high and does not fit ceiling range y 32 to 38"}, {"empty", "ceiling range y 50 to 40 is empty"},
                {"negative", "ceiling range y -1 to 40 is not inside the world"}, {"above", "ceiling range y 32 to 256 is not inside the world"},
                {"touching", "ceilingFreeDistance 0 is less than 1"}, {"loose", "nothing would hold it to the ceiling"},
                {"beside", "has a block at 15 7 15 in its highest layer, outside its structure space"}, {"cleared", "has a clear space above its highest block"}};
        for (String[] e : refused) {
            java.util.List<String> reasons = registry.get(id.apply(e[0])).disabledReasons();
            assertTrue(reasons.size() == 1 && reasons.get(0).contains(e[1]), e[0] + " " + reasons);
        }
        assertTrue(registry.get(id.apply("ground")).enabled());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:ground is on the ground surface, so its ceilingFreeDistance")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:ok")), "nothing to say about a plain ceiling type");
    }

    @Test
    void islandTypesAreCheckedAgainstTheirWaterAndFill() {
        net.minecraft.init.Bootstrap.register();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:isle", structure(16, 8, 16, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {15, 7, 15, 0}}));
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.Function<String, ResourceLocation> id = name -> new ResourceLocation("test:" + name);
        java.util.function.Supplier<StructureTypeSpec.Builder> isle = () -> StructureTypeSpec.builder().template(id.apply("isle")).chance(0.1).island();
        registry.register(id.apply("ok"), isle.get().build());
        registry.register(id.apply("deep"), isle.get().waterDepth(4, 30).islandFill(net.minecraft.init.Blocks.SANDSTONE.getDefaultState()).build());
        registry.register(id.apply("dry"), isle.get().waterDepth(0, 30).build());
        registry.register(id.apply("empty"), isle.get().waterDepth(9, 8).build());
        registry.register(id.apply("torch"), isle.get().islandFill(net.minecraft.init.Blocks.TORCH.getDefaultState()).build());
        registry.register(id.apply("nothing"), isle.get().islandFill(null).build());
        registry.register(id.apply("unused"), isle.get().foundationDepth(3).build());
        registry.register(id.apply("ground"), StructureTypeSpec.builder().template(id.apply("isle")).chance(0.1).waterDepth(3, 9).build());
        registry.closeAndLoad(env, env, NO_PACK);
        for (String good : new String[] {"ok", "deep", "unused", "ground"}) {
            assertTrue(registry.get(id.apply(good)).enabled(), good + registry.get(id.apply(good)).disabledReasons());
        }
        StructureType ok = registry.get(id.apply("ok"));
        assertTrue(ok.spec().placementMode() == StructureTypeSpec.PlacementMode.ISLAND && ok.builtInParts(), "an island is built in parts at any size");
        assertEquals(1, ok.minWaterDepth(ok.templates().get(0)), "no layer below the ground layer still needs water");
        assertEquals(4, registry.get(id.apply("deep")).minWaterDepth(ok.templates().get(0)));
        for (String bad : new String[] {"dry", "empty", "torch", "nothing"}) {
            assertEquals(1, registry.get(id.apply(bad)).disabledReasons().size(), bad + registry.get(id.apply(bad)).disabledReasons());
            assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:" + bad)), bad + report.warns);
        }
        assertTrue(registry.get(id.apply("torch")).disabledReasons().get(0).contains("torch"), registry.get(id.apply("torch")).disabledReasons().toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is an island, so its foundation depth")), report.warns.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:ground is on the ground surface, so its")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:ok") || w.contains("test:deep")), report.warns.toString());
    }

    @Test
    void aTypeWithAWayInNeedsADoorForItSoundSizesAndRoom() {
        net.minecraft.init.Bootstrap.register();
        String door = "{\"format\": 2, \"doors\": [{\"name\": \"a\", \"kind\": \"KIND\", \"cells\": [[3,1,0],[3,2,0]]}]}";
        String both = "{\"format\": 2, \"doors\": [{\"name\": \"a\", \"kind\": \"way_in\", \"cells\": [[3,1,0],[3,2,0]]}, "
                + "{\"name\": \"b\", \"kind\": \"way_in\", \"cells\": [[3,1,6],[3,2,6]]}]}";
        BlockFiles files = new BlockFiles().put("test:crypt", 7, 5, 7, door.replace("KIND", "way_in")).put("test:rooms", 7, 5, 7, door.replace("KIND", "room"))
                .put("test:both", 7, 5, 7, both)
                .put("test:pool", 7, 5, 7, door.replace("KIND", "way_in"), "1,4,0 water").put("test:far_pool", 7, 5, 7, door.replace("KIND", "way_in"), "1,3,1 lava").put("test:long", 7, 5, 100, door.replace("KIND", "way_in"));
        String two = "{\"format\": 2, \"doors\": [{\"name\": \"a\", \"kind\": \"way_in\", \"cells\": [[3,1,0],[4,2,0]]}]}";
        files.put("test:side", 8, 5, 7, two, "6,1,0 water").put("test:far_side", 8, 5, 7, two, "0,1,0 water", "7,1,0 water");
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.Function<String, ResourceLocation> id = name -> new ResourceLocation("test:" + name);
        java.util.function.Function<String, StructureTypeSpec.Builder> spec = name -> StructureTypeSpec.builder().template(id.apply(name)).chance(0.1).underground(10, 40);
        registry.register(id.apply("ok"), spec.apply("crypt").cavePath().build());
        registry.register(id.apply("full"), spec.apply("both").cavePath(60).waySize(5, 5).wayLining(net.minecraft.init.Blocks.STONEBRICK.getDefaultState()).build());
        registry.register(id.apply("edge"), spec.apply("long").cavePath(28).build());
        String[][] bad = {{"rooms", "has no door of kind way_in"}, {"short", "outside 4 to 64"}, {"far", "outside 4 to 64"}, {"wide", "outside 1 to 5 wide"},
                {"low", "outside 1 to 5 wide"}, {"torch", "torch"}, {"gravel", "falls down"}, {"pool", "has water or lava at 1 4 0, beside its door a"}, {"side", "has water or lava at 6 1 0, beside its door a"},
                {"big", "takes 7 by 129 columns"}, {"deep", "takes 7 by 164 columns"}, {"low_sky", "surfacePath 3 is outside 4 to 64"},
                {"high_sky", "surfacePath 65"}};
        registry.register(id.apply("rooms"), spec.apply("rooms").cavePath().build());
        registry.register(id.apply("short"), spec.apply("crypt").cavePath(3).build());
        registry.register(id.apply("far"), spec.apply("crypt").cavePath(65).build());
        registry.register(id.apply("wide"), spec.apply("crypt").cavePath().waySize(6, 3).build());
        registry.register(id.apply("low"), spec.apply("crypt").cavePath().waySize(3, 1).build());
        registry.register(id.apply("torch"), spec.apply("crypt").cavePath().wayLining(net.minecraft.init.Blocks.TORCH.getDefaultState()).build());
        registry.register(id.apply("gravel"), spec.apply("crypt").cavePath().wayLining(net.minecraft.init.Blocks.GRAVEL.getDefaultState()).build());
        registry.register(id.apply("pool"), spec.apply("pool").cavePath().build());
        registry.register(id.apply("far_pool"), spec.apply("far_pool").cavePath().build());
        registry.register(id.apply("side"), spec.apply("side").cavePath().build());
        registry.register(id.apply("far_side"), spec.apply("far_side").cavePath().build());
        registry.register(id.apply("big"), spec.apply("long").cavePath(29).build());
        registry.register(id.apply("deep"), spec.apply("long").cavePath(28).surfacePath().build());
        registry.register(id.apply("low_sky"), spec.apply("crypt").cavePath().surfacePath(3).build());
        registry.register(id.apply("high_sky"), spec.apply("crypt").surfacePath(65).build());
        // One door gets a way, so two doors on opposite sides do not count twice.
        registry.register(id.apply("twice"), spec.apply("both").cavePath(8).surfacePath(64).build());
        registry.register(id.apply("nether"), spec.apply("crypt").surfacePath().allowDimensions(-1, 0).build());
        registry.register(id.apply("nether_both"), spec.apply("crypt").surfacePath().cavePath().allowDimensions(-1, 0).build());
        registry.register(id.apply("ground"), StructureTypeSpec.builder().template(id.apply("rooms")).chance(0.1).cavePath().build());
        registry.register(id.apply("unused"), spec.apply("crypt").waySize(2, 2).build());
        registry.closeAndLoad(files, files, NO_PACK);
        for (String good : new String[] {"ok", "far_pool", "far_side", "full", "edge", "ground", "unused", "twice", "nether", "nether_both"}) {
            assertTrue(registry.get(id.apply(good)).enabled(), good + registry.get(id.apply(good)).disabledReasons());
        }
        for (String[] b : bad) {
            java.util.List<String> reasons = registry.get(id.apply(b[0])).disabledReasons();
            assertTrue(reasons.size() == 1 && reasons.get(0).contains(b[1]), b[0] + reasons);
            assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:" + b[0])), b[0] + report.warns);
        }
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:ground is on the ground surface, so its cave path and surface path")), report.warns.toString());
        StructureTypeSpec nether = registry.get(id.apply("nether")).spec();
        assertEquals(java.util.Collections.singletonList("Structure type test:nether is underground with a way in from the surface only, and allows dimension the_nether,"
                + " where that kind of structure does not work; it is never placed there."), DimensionRule.warnings(id.apply("nether"), nether, new FakeEnvironment()));
        assertEquals("0 (overworld)", DimensionRule.describe(nether, new FakeEnvironment()));
        assertTrue(DimensionRule.warnings(id.apply("nether_both"), registry.get(id.apply("nether_both")).spec(), new FakeEnvironment()).isEmpty());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:nether_both") && w.contains("no effect")), report.warns.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused asks for no way in")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("no effect") && (w.contains("test:ok") || w.contains("test:full"))), report.warns.toString());
        assertEquals(100 + 2 * 28, registry.widestLand(), "the longest way in on either side of the longest crypt");
        registry = new DefinitionRegistry(new RecordingReport());
        registry.register(id.apply("up"), spec.apply("crypt").cavePath(8).surfacePath(40).build());
        registry.closeAndLoad(files, files, NO_PACK);
        assertEquals(7 + 2 * 40, registry.widestLand());
    }

    @Test
    void aCoastTypeNeedsAMarkedFront() {
        net.minecraft.init.Bootstrap.register();
        FakeEnvironment env = new FakeEnvironment();
        for (String name : new String[] {"marked", "plain", "wrong", "old"}) {
            env.template("test:" + name, structure(4, 6, 4, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {3, 5, 3, 0}}));
        }
        env.sidecar("test:marked", "{\"format\": 2, \"ground_level\": 2, \"front\": \"east\"}");
        env.sidecar("test:wrong", "{\"format\": 2, \"front\": \"up\"}");
        env.sidecar("test:old", "{\"front\": \"east\"}");
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.Function<String, ResourceLocation> id = name -> new ResourceLocation("test:" + name);
        java.util.function.Function<String, StructureTypeSpec.Builder> coast = name -> StructureTypeSpec.builder().template(id.apply(name)).chance(0.1).coast();
        for (String name : new String[] {"marked", "plain", "wrong", "old"}) {
            registry.register(id.apply(name), coast.apply(name).build());
        }
        registry.register(id.apply("ground"), StructureTypeSpec.builder().template(id.apply("plain")).chance(0.1).build());
        registry.register(id.apply("dry"), coast.apply("marked").waterDepth(0, 9).build());
        registry.register(id.apply("set"), coast.apply("marked").waterDepth(3, 3).foundationDepth(3).maxGroundVariation(2).build());
        registry.register(id.apply("gate"), StructureTypeSpec.builder().template(id.apply("marked")).chance(0.1).mountainSide().foundationDepth(9).build());
        registry.register(id.apply("open"), StructureTypeSpec.builder().template(id.apply("plain")).chance(0.1).mountainSide().build());
        registry.register(id.apply("steep"), StructureTypeSpec.builder().template(id.apply("marked")).chance(0.1).mountainSide().maxGroundVariation(9).build());
        registry.register(id.apply("unused"), coast.apply("marked").islandFill(net.minecraft.init.Blocks.DIRT.getDefaultState()).build());
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(id.apply("open")).disabledReasons().toString().contains("cannot be turned out of the mountain"), registry.get(id.apply("open")).disabledReasons().toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:steep is in a mountain side, so its ground variation")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:gate")), report.warns.toString());
        for (String good : new String[] {"marked", "ground", "set", "unused", "gate", "steep"}) {
            assertTrue(registry.get(id.apply(good)).enabled(), good + registry.get(id.apply(good)).disabledReasons());
        }
        assertTrue(registry.get(id.apply("marked")).builtInParts());
        assertEquals(3, registry.get(id.apply("marked")).templates().get(0).declarations().front());
        assertTrue(registry.get(id.apply("plain")).disabledReasons().toString().contains("has no marked front"), registry.get(id.apply("plain")).disabledReasons().toString());
        assertTrue(registry.get(id.apply("wrong")).disabledReasons().toString().contains("must be north, south, east or west"), registry.get(id.apply("wrong")).disabledReasons().toString());
        assertTrue(registry.get(id.apply("old")).disabledReasons().toString().contains("needs \"format\": 2"), registry.get(id.apply("old")).disabledReasons().toString());
        assertTrue(registry.get(id.apply("dry")).disabledReasons().toString().contains("waterDepth 0"), registry.get(id.apply("dry")).disabledReasons().toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is on a coast, so its island fill")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:set") || w.contains("test:marked")), report.warns.toString());
    }

    @Test
    void shipTypesAreCheckedAgainstTheirWater() {
        net.minecraft.init.Bootstrap.register();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:hull", structure(4, 6, 4, new String[] {"minecraft:stonebrick", "minecraft:air"}, new int[][] {{0, 0, 0, 0}, {3, 5, 3, 0}, {1, 1, 1, 1}}));
        env.sidecar("test:hull", "{\"ground_level\": 2}");
        env.template("test:wet", structure(4, 6, 4, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}, {3, 5, 3, 0}}));
        env.sidecar("test:wet", "{\"ground_level\": 2, \"access\": [{\"route\": [[0,2,1],[0,3,1]]}]}");
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        java.util.function.Function<String, ResourceLocation> id = name -> new ResourceLocation("test:" + name);
        java.util.function.Function<String, StructureTypeSpec.Builder> ship = name -> StructureTypeSpec.builder().template(id.apply(name)).chance(0.1).ship();
        registry.register(id.apply("ok"), ship.apply("hull").build());
        registry.register(id.apply("deep"), ship.apply("hull").waterDepth(9, 3).build());
        registry.register(id.apply("dry"), ship.apply("hull").waterDepth(0, 9).build());
        registry.register(id.apply("route"), ship.apply("wet").build());
        registry.register(id.apply("unused"), ship.apply("hull").foundationDepth(3).islandFill(net.minecraft.init.Blocks.DIRT.getDefaultState()).build());
        registry.closeAndLoad(env, env, NO_PACK);
        for (String good : new String[] {"ok", "deep", "unused"}) {
            assertTrue(registry.get(id.apply(good)).enabled(), good + registry.get(id.apply(good)).disabledReasons());
        }
        assertTrue(registry.get(id.apply("ok")).builtInParts(), "a ship is built in parts at any size");
        assertTrue(registry.get(id.apply("dry")).disabledReasons().toString().contains("waterDepth 0"), registry.get(id.apply("dry")).disabledReasons().toString());
        assertTrue(registry.get(id.apply("route")).disabledReasons().toString().contains("a ship needs a clear space there"), registry.get(id.apply("route")).disabledReasons().toString());
        assertTrue(report.infos.stream().anyMatch(i -> i.contains("test:ok") && i.contains("on a ship they stay under water")), report.infos.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is a ship, so its island fill")), report.warns.toString());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:unused is a ship, so its foundation depth")), report.warns.toString());
        assertFalse(report.warns.stream().anyMatch(w -> w.contains("test:ok") || w.contains("test:deep")), report.warns.toString());
    }

    @Test
    void anIslandTellsWhichOfItsAirStaysUnderWaterAndNeedsADryEntrance() {
        net.minecraft.init.Bootstrap.register();
        // A floor with four air cells in the file: two at or below the ground layer, one of them cleared, and two above.
        String space = "{\"ground_level\": 2, \"clear\": [[[1,2,1],[1,2,1]]]";
        String[][] cases = {
            {"cellar", space + "}"},
            {"wet", space + ", \"access\": [{\"route\": [[0,2,0],[1,2,0]]}]}"},
            {"dry", space + ", \"access\": [{\"route\": [[1,2,1],[1,3,1]]}]}"},
        };
        FakeEnvironment env = new FakeEnvironment();
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        for (String[] c : cases) {
            env.template("test:" + c[0], structure(3, 6, 3, new String[] {"minecraft:stonebrick", "minecraft:air"},
                    new int[][] {{0, 0, 0, 0}, {1, 0, 1, 0}, {2, 1, 2, 1}, {1, 2, 1, 1}, {1, 3, 1, 1}, {2, 5, 2, 1}}));
            env.sidecar("test:" + c[0], c[1]);
            registry.register(new ResourceLocation("test", c[0]), StructureTypeSpec.builder().template(new ResourceLocation("test", c[0])).chance(0.1).island().build());
        }
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:cellar")).enabled());
        assertTrue(report.infos.stream().anyMatch(i -> i.contains("test:cellar") && i.contains("has 1 air cell(s) at or below its ground layer")), report.infos.toString());
        assertTrue(registry.get(new ResourceLocation("test:dry")).enabled(), registry.get(new ResourceLocation("test:dry")).disabledReasons().toString());
        List<String> why = registry.get(new ResourceLocation("test:wet")).disabledReasons();
        assertEquals(1, why.size(), why.toString());
        assertTrue(why.get(0).contains("entrance route through water at 0,2,0"), why.toString());
    }

    @Test
    void chanceZeroIsReportedAsInformation() {
        RecordingReport report = new RecordingReport();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(report);
        registry.register(new ResourceLocation("test:a"), StructureTypeSpec.builder().template(new ResourceLocation("test:a")).build());
        registry.closeAndLoad(env, env, NO_PACK);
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
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:boom")).disabledReasons().get(0).startsWith("template test:boom cannot be checked"));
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
        registry.closeAndLoad(env, env, NO_PACK);
        String nulls = String.join("\n", registry.get(new ResourceLocation("test:nulls")).disabledReasons());
        for (String expected : new String[] {"occurrenceLimit has no scope", "biomeCheck has no value", "marker loot has no handler"}) {
            assertTrue(nulls.contains(expected), "missing " + expected + " in " + nulls);
        }
        List<String> reasons = registry.get(new ResourceLocation("test:a")).disabledReasons();
        String all = String.join("\n", reasons);
        for (String expected : new String[] {"chance", "spacing", "occurrenceLimit", "maxGroundVariation", "foundationDepth", "rotations names no turn"}) {
            assertTrue(all.contains(expected), "missing " + expected + " in " + all);
        }
        assertTrue(registry.get(new ResourceLocation("test:none")).disabledReasons().contains("no template given; it needs \"template\", \"packTemplate\", \"bridge\" or \"randomRooms\""));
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
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:a")).enabled());
        String all = String.join("\n", report.warns);
        assertTrue(all.contains("nomod:biome"), all);
        assertTrue(all.contains("NOT_A_TYPE"), all);
        assertTrue(all.contains("marker loot but no handler"), all);
        assertTrue(all.contains("handler for marker spawner"), all);
    }

    @Test
    void theDimensionsATypeNamesAreCheckedWhenEveryDimensionIsKnown() {
        RecordingReport report = new RecordingReport();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:a", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(report);
        ResourceLocation a = new ResourceLocation("test:a");
        Map<String, StructureTypeSpec.Builder> specs = new java.util.LinkedHashMap<>();
        specs.put("open", StructureTypeSpec.builder());
        specs.put("nether", StructureTypeSpec.builder().underground(10, 60).allowDimensions(-1).allowDimensionTypes("the_nether"));
        specs.put("typo", StructureTypeSpec.builder().underground(10, 60).allowDimensions(-1).allowDimensionTypes("The Nether"));
        specs.put("island_end", StructureTypeSpec.builder().island().allowDimensionTypes("the_end"));
        specs.put("denied", StructureTypeSpec.builder().island().allowDimensions(0, 1).denyDimensionTypes("the_end"));
        specs.put("later", StructureTypeSpec.builder().allowDimensions(99));
        for (Map.Entry<String, StructureTypeSpec.Builder> e : specs.entrySet()) {
            registry.register(new ResourceLocation("test:" + e.getKey()), e.getValue().template(a).chance(0.1).build());
        }
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(report.warns.stream().noneMatch(w -> w.contains("dimension")), "a mod may still add dimensions: " + report.warns);
        report.warns.clear();
        registry.checkDimensions();
        assertEquals(Arrays.asList(
                "Structure type test:typo names dimension type The Nether, which no dimension has; the name has no effect.",
                "Structure type test:island_end is an island and allows dimension the_end, where that kind of structure does not work; it is never placed there."),
                report.warns);
        assertTrue(registry.validate(new ResourceLocation("test:typo"), null).warnings.contains(report.warns.get(0)));
        String[][] expected = {{"open", "every dimension with sky light that is not denied"}, {"nether", "-1 (the_nether), the_nether"},
                {"typo", "-1 (the_nether)"}, {"island_end", "none"}, {"denied", "0 (overworld)"}, {"later", "99 (not registered)"}};
        for (String[] e : expected) {
            assertEquals(e[1], registry.dimensions(registry.get(new ResourceLocation("test:" + e[0]))), e[0]);
        }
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

    // Authoring: capture, declare, validate.

    private static VolumeSet one(Box b) {
        return VolumeSet.of(b);
    }

    @Test
    void theSidecarWriterWritesWhatTheReaderReads() {
        Declarations d = new Declarations(2, one(Box.between(0, 0, 0, 8, 7, 8)),
                Arrays.asList(new Marker("loot", 2, 1, 6, 3), new Marker("door", 4, 1, 0, 0)),
                Arrays.asList(new AccessVolume(Box.between(4, 5, 0, 4, 6, 2), one(Box.between(4, 4, 0, 4, 4, 2))),
                        new AccessVolume(Box.between(0, 1, 0, 0, 2, 0), VolumeSet.empty())),
                VolumeSet.of(Box.between(0, 5, 0, 8, 7, 8), Box.between(4, 4, 3, 4, 4, 5)), one(Box.between(1, 1, 1, 1, 1, 1)),
                one(Box.between(0, 0, 0, 0, 0, 0)));
        List<String> problems = new ArrayList<>();
        Declarations back = SidecarReader.read(new StringReader(SidecarWriter.write(d)), problems);
        assertEquals(2, back.clear().boxes().size());
        assertEquals(new ArrayList<String>(), problems);
        assertEquals(2, back.groundLevel());
        assertEquals(d.structureSpace(), back.structureSpace());
        assertEquals(d.clear(), back.clear());
        assertEquals(d.preserve(), back.preserve());
        assertEquals(d.terrainChange(), back.terrainChange());
        assertEquals(2, back.markers().size());
        for (int i = 0; i < 2; i++) {
            Marker a = d.markers().get(i);
            Marker b = back.markers().get(i);
            assertEquals(a.name() + a.x() + a.y() + a.z() + a.facingIndex(), b.name() + b.x() + b.y() + b.z() + b.facingIndex());
        }
        assertEquals(2, back.access().size());
        for (int i = 0; i < 2; i++) {
            assertEquals(d.access().get(i).route(), back.access().get(i).route());
            assertEquals(d.access().get(i).support(), back.access().get(i).support());
        }

        String empty = SidecarWriter.write(Declarations.none());
        assertTrue(empty.contains("\"format\": 1") && !empty.contains("markers") && !empty.contains("ground_level"), empty);
        Declarations none = SidecarReader.read(new StringReader(empty), problems);
        assertEquals(new ArrayList<String>(), problems);
        assertEquals(0, none.groundLevel());
        assertTrue(none.markers().isEmpty() && none.access().isEmpty() && none.clear().isEmpty());
    }

    @Test
    void declarationsAreAddedAndRemovedOneByOne() {
        Declarations d = Declarations.none()
                .withMarker(new Marker("loot", 1, 1, 1, 2))
                .withMarker(new Marker("door", 2, 1, 0, 0))
                .withAccess(new AccessVolume(Box.between(3, 1, 0, 3, 2, 0), VolumeSet.empty()))
                .withAccess(new AccessVolume(Box.between(0, 1, 3, 0, 2, 3), one(Box.between(0, 0, 3, 0, 0, 3))))
                .withSpace(Declarations.Space.CLEAR, Box.between(1, 1, 1, 2, 2, 2))
                .withSpace(Declarations.Space.CLEAR, Box.between(4, 1, 4, 5, 2, 5))
                .withSpace(Declarations.Space.PRESERVE, Box.between(0, 0, 0, 0, 0, 0))
                .withSpace(Declarations.Space.TERRAIN_CHANGE, Box.between(6, 0, 6, 6, 0, 6))
                .withSpace(Declarations.Space.STRUCTURE_SPACE, Box.between(0, 0, 0, 6, 3, 6))
                .withGroundLevel(2);
        assertEquals(2, d.groundLevel());
        assertEquals(Arrays.asList("loot", "door"), Arrays.asList(d.markers().get(0).name(), d.markers().get(1).name()));
        assertEquals(2, d.access().size());
        assertEquals(VolumeSet.of(Box.between(1, 1, 1, 2, 2, 2), Box.between(4, 1, 4, 5, 2, 5)), d.clear());
        assertEquals(one(Box.between(0, 0, 0, 0, 0, 0)), d.preserve());
        assertEquals(one(Box.between(6, 0, 6, 6, 0, 6)), d.terrainChange());
        assertEquals(one(Box.between(0, 0, 0, 6, 3, 6)), d.structureSpace());

        // A marker of the same name replaces the earlier one in its place.
        assertTrue(d.hasMarker("loot"));
        Declarations moved = d.withMarker(new Marker("loot", 5, 1, 5, 3));
        assertEquals(2, moved.markers().size());
        assertEquals("loot" + 5 + 3, moved.markers().get(0).name() + moved.markers().get(0).x() + moved.markers().get(0).facingIndex());

        assertEquals(Collections.singletonList("door"), Collections.singletonList(d.withoutMarker("loot").markers().get(0).name()));
        assertNull(d.withoutMarker("none"));
        assertEquals(Box.between(0, 1, 3, 0, 2, 3), d.withoutAccess(0).access().get(0).route());
        assertNull(d.withoutAccess(2));
        assertNull(d.withoutAccess(-1));
        assertEquals(one(Box.between(1, 1, 1, 2, 2, 2)), d.withoutSpace(Declarations.Space.CLEAR, 1).clear());
        assertNull(d.withoutSpace(Declarations.Space.PRESERVE, 1));
        assertTrue(d.withoutSpace(Declarations.Space.STRUCTURE_SPACE, 0).structureSpace().isEmpty());
        assertEquals(d.clear(), d.withoutSpace(Declarations.Space.PRESERVE, 0).clear(), "other kinds are kept");

        assertEquals(Declarations.Space.TERRAIN_CHANGE, Declarations.Space.byKey("terrain_change"));
        assertNull(Declarations.Space.byKey("marker"));
        assertEquals(2, Marker.facingIndexOf("North"));
        assertEquals(-1, Marker.facingIndexOf("up"));
        assertEquals("east", new Marker("m", 0, 0, 0, 3).facingName());
    }

    @Test
    void captureLimitsAndItemsLeftInBlockData() {
        assertNull(Exports.sizeRefusal(Box.between(0, 0, 0, 127, 255, 127), 256));
        assertNotNull(Exports.sizeRefusal(Box.between(0, 0, 0, 128, 10, 0), 256));
        assertNotNull(Exports.sizeRefusal(Box.between(0, 0, 0, 0, 10, 128), 256));
        assertNotNull(Exports.sizeRefusal(Box.between(0, -1, 0, 0, 10, 0), 256));
        assertNotNull(Exports.sizeRefusal(Box.between(0, 0, 0, 0, 256, 0), 256));

        NBTTagCompound t = structure(2, 1, 1, new String[] {"minecraft:jukebox", "minecraft:chest"}, new int[][] {{0, 0, 0, 0}, {1, 0, 0, 1}});
        NBTTagList blocks = t.getTagList("blocks", 10);
        NBTTagCompound record = new NBTTagCompound();
        record.setString("id", "minecraft:record_13");
        record.setByte("Count", (byte) 1);
        NBTTagCompound jukebox = new NBTTagCompound();
        jukebox.setTag("RecordItem", record);
        blocks.getCompoundTagAt(0).setTag("nbt", jukebox);
        NBTTagCompound modded = new NBTTagCompound();
        NBTTagCompound inventory = new NBTTagCompound();
        NBTTagList stacks = new NBTTagList();
        stacks.appendTag(record.copy());
        inventory.setTag("Stacks", stacks);
        modded.setTag("Inventory", inventory);
        blocks.getCompoundTagAt(1).setTag("nbt", modded);

        assertEquals(1, Exports.removeContents(t), "a jukebox's record is a container's contents");
        assertFalse(t.getTagList("blocks", 10).getCompoundTagAt(0).getCompoundTag("nbt").hasKey("RecordItem"));
        assertEquals(Collections.singletonList("1,0,0"), Exports.itemsKept(t), "an item under a key of a mod's own is reported");

        // A block entity's own id and a count field of its own are not an item.
        NBTTagCompound counter = new NBTTagCompound();
        counter.setString("id", "somemod:counter");
        counter.setInteger("Count", 4);
        NBTTagCompound one = structure(1, 1, 1, new String[] {"minecraft:chest"}, new int[][] {{0, 0, 0, 0}});
        one.getTagList("blocks", 10).getCompoundTagAt(0).setTag("nbt", counter);
        assertEquals(Collections.<String>emptyList(), Exports.itemsKept(one));
    }

    @Test
    void savingAndEditingAnExport(@TempDir Path dir) throws Exception {
        Exports exports = Exports.inServerFolder(dir.toFile());
        assertEquals(new java.io.File(dir.toFile(), "structureabstractions/exports"), exports.folder());
        Exports.CaptureInfo info = new Exports.CaptureInfo(10, 60, 10, 3, 2, 3, 0);
        Exports.Captured first = new Exports.Captured(structure(3, 2, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}), 0,
                Collections.<String>emptyList(), null, null, false);
        assertFalse(exports.save("ruin", first, info, false), "a new export gets an empty sidecar");
        assertTrue(exports.sidecar("ruin").isFile());
        Exports.ExportException exists = org.junit.jupiter.api.Assertions.assertThrows(Exports.ExportException.class,
                () -> exports.save("ruin", first, info, false));
        assertTrue(exists.getMessage().contains("add replace"), exists.getMessage());

        // An existing export is refused before the world is read: no world is given here.
        Exports.ExportException early = org.junit.jupiter.api.Assertions.assertThrows(Exports.ExportException.class,
                () -> exports.captureAndSave("ruin", null, Box.between(0, 0, 0, 2, 1, 2), false, false, false));
        assertTrue(early.getMessage().contains("add replace"), early.getMessage());

        exports.saveDeclarations("ruin", exports.declarations("ruin").withMarker(new Marker("loot", 1, 0, 1, 2)));
        assertTrue(exports.save("ruin", first, info, true), "replace keeps the sidecar");
        assertTrue(exports.declarations("ruin").hasMarker("loot"));

        assertEquals(60, exports.captureInfo("ruin", 0).originY);
        Exports.ExportException elsewhere = org.junit.jupiter.api.Assertions.assertThrows(Exports.ExportException.class,
                () -> exports.captureInfo("ruin", -1));
        assertTrue(elsewhere.getMessage().contains("dimension 0"), elsewhere.getMessage());
        org.junit.jupiter.api.Assertions.assertThrows(Exports.ExportException.class, () -> exports.captureInfo("missing", 0));
        assertEquals(5, info.toTemplateY(65));

        Files.write(exports.sidecar("ruin").toPath(), "{\"markrs\": []}".getBytes(StandardCharsets.UTF_8));
        Exports.ExportException unreadable = org.junit.jupiter.api.Assertions.assertThrows(Exports.ExportException.class,
                () -> exports.declarations("ruin"));
        assertTrue(unreadable.getMessage().contains("unknown key"), unreadable.getMessage());
    }

    @Test
    void captureWithoutContentsEmptiesContainersAndKeepsOtherData() {
        NBTTagCompound t = structure(2, 1, 1, new String[] {"minecraft:chest", "minecraft:furnace"}, new int[][] {{0, 0, 0, 0}, {1, 0, 0, 1}});
        NBTTagList blocks = t.getTagList("blocks", 10);
        NBTTagCompound chest = new NBTTagCompound();
        NBTTagList items = new NBTTagList();
        NBTTagCompound diamond = new NBTTagCompound();
        diamond.setString("id", "minecraft:diamond");
        items.appendTag(diamond);
        chest.setTag("Items", items);
        chest.setString("LootTable", "minecraft:chests/simple_dungeon");
        chest.setLong("LootTableSeed", 5);
        chest.setString("CustomName", "Kept");
        blocks.getCompoundTagAt(0).setTag("nbt", chest);
        NBTTagCompound furnace = new NBTTagCompound();
        furnace.setShort("BurnTime", (short) 7);
        blocks.getCompoundTagAt(1).setTag("nbt", furnace);

        assertEquals(1, Exports.removeContents(t));
        NBTTagCompound after = t.getTagList("blocks", 10).getCompoundTagAt(0).getCompoundTag("nbt");
        assertFalse(after.hasKey("Items"));
        assertFalse(after.hasKey("LootTable"));
        assertFalse(after.hasKey("LootTableSeed"));
        assertEquals("Kept", after.getString("CustomName"));
        assertEquals(7, t.getTagList("blocks", 10).getCompoundTagAt(1).getCompoundTag("nbt").getShort("BurnTime"));
        assertEquals(0, Exports.removeContents(t), "nothing is left to remove");
    }

    @Test
    void captureWithoutContentsEmptiesTheStorageModsButNoOtherBlockWithTheirKeys() throws Exception {
        // The keys that Colossal Chests 1.7.3 and Simple Storage Network 2.0.1 save.
        String chest = "renderOffset:{x:0.5d,y:-0.5d,z:0.5d},interfaceLocations:{collection:[{element:[I;-39,41,-201]},"
                + "{element:[I;-38,41,-201]}],elementType:\"net.minecraft.util.math.Vec3i\"},rotatable:0b,size:[I;1,1,1],_modVersion:1,"
                + "rotation:2,materialId:0";
        String diamonds = "[{Slot:0,id:\"minecraft:diamond\",Count:17,Damage:0s}]";
        String cable = "{connectable:{self:{X:-40,Y:41,Dim:0,Z:-201},master:{X:-42,Y:41,Dim:0,Z:-201}},itemStorage:{inventoryFace:\"east\","
                + "filters:{Size:18,Items:[],rules:{nbt:0b,ores:0b,meta:0b,whitelist:0b}},prio:0,operation:{mustBeSmaller:0b,"
                + "stack:{id:\"minecraft:air\",Count:1b,Damage:0s},limit:0},way:\"BOTH\"},id:\"storagenetwork:tilekabellink\",direction:5}";
        String[] before = {
            "{id:\"colossalchests:colossal_chest\"," + chest + ",items:" + diamonds + "}",
            "{id:\"colossalchests:colossal_chest\"," + chest + ",items:[],lastValidInventory:{items:" + diamonds + "}}",
            "{id:\"colossalchests:uncolossal_chest\",rotation:2,items:" + diamonds + "}",
            "{id:\"storagenetwork:tilerequest\",sort:\"NAME\",dir:0b,matrix:" + diamonds + "}",
            "{id:\"storagenetwork:tilecontrol\",sort:\"NAME\",dir:0b,matrix:" + diamonds + "}",
            cable,
            "{id:\"othermod:sorter\",items:" + diamonds + ",matrix:" + diamonds + "}"};
        String[] after = {
            "{id:\"colossalchests:colossal_chest\"," + chest + "}",
            "{id:\"colossalchests:colossal_chest\"," + chest + "}",
            "{id:\"colossalchests:uncolossal_chest\",rotation:2}",
            "{id:\"storagenetwork:tilerequest\",sort:\"NAME\",dir:0b}",
            "{id:\"storagenetwork:tilecontrol\",sort:\"NAME\",dir:0b}",
            cable,
            before[6]};
        int[][] places = new int[before.length][];
        for (int i = 0; i < places.length; i++) {
            places[i] = new int[] {i, 0, 0, 0};
        }
        NBTTagCompound t = structure(before.length, 1, 1, new String[] {"minecraft:chest"}, places);
        NBTTagList blocks = t.getTagList("blocks", 10);
        for (int i = 0; i < before.length; i++) {
            blocks.getCompoundTagAt(i).setTag("nbt", net.minecraft.nbt.JsonToNBT.getTagFromJson(before[i]));
        }

        assertEquals(5, Exports.removeContents(t));
        for (int i = 0; i < after.length; i++) {
            assertEquals(net.minecraft.nbt.JsonToNBT.getTagFromJson(after[i]), blocks.getCompoundTagAt(i).getCompoundTag("nbt"));
        }
        assertEquals(Collections.singletonList("6,0,0"), Exports.itemsKept(t),
                "the other mod's items are reported, the cable's empty stack is not");
    }

    @Test
    void anEmptyStackIsNotReportedButItemsInsideItAre() throws Exception {
        String[] data = {"{a:{id:\"minecraft:stone\",Count:0b}}", "{a:{id:\"minecraft:stone\",Count:-1b}}", "{a:[{id:\"minecraft:air\",Count:1b}]}",
            "{a:{id:\"x:bag\",Count:0,stored:[{id:\"minecraft:stone\",Count:1b}]}}", "{a:{id:\"minecraft:stone\",Count:256}}"};
        NBTTagCompound t = structure(5, 1, 1, new String[] {"minecraft:chest"}, new int[][] {{0, 0, 0, 0}, {1, 0, 0, 0}, {2, 0, 0, 0}, {3, 0, 0, 0},
            {4, 0, 0, 0}});
        for (int i = 0; i < data.length; i++) {
            t.getTagList("blocks", 10).getCompoundTagAt(i).setTag("nbt", net.minecraft.nbt.JsonToNBT.getTagFromJson(data[i]));
        }
        assertEquals(java.util.Arrays.asList("3,0,0", "4,0,0"), Exports.itemsKept(t));
    }

    @Test
    void exportNamesAndPositions() {
        assertTrue(Exports.validName("ruin_a"));
        assertTrue(Exports.validName("ruin-2.b"));
        assertFalse(Exports.validName("Ruin"));
        assertFalse(Exports.validName("../x"));
        assertFalse(Exports.validName("a/b"));
        assertFalse(Exports.validName(""));
        assertFalse(Exports.validName(".hidden"));
        StringBuilder long65 = new StringBuilder();
        for (int i = 0; i < 65; i++) {
            long65.append('a');
        }
        assertFalse(Exports.validName(long65.toString()));
        assertEquals(new ResourceLocation("exports:ruin_a"), Exports.id("ruin_a"));

        Exports.CaptureInfo info = new Exports.CaptureInfo(100, 64, -20, 9, 5, 9, 0);
        assertArrayEquals(new int[] {2, 1, 6}, info.toTemplate(102, 65, -14));
        assertEquals(Box.between(0, 0, 0, 8, 4, 8), info.size);
        assertEquals(Box.between(4, 5, 0, 4, 6, 2), info.toTemplate(Box.between(104, 69, -20, 104, 70, -18)));
    }

    @Test
    void anExportIsCheckedByTheSameReaderAsAModsTemplate(@TempDir Path dir) throws IOException {
        Exports exports = new Exports(dir.resolve("exports").toFile());
        FakeEnvironment game = new FakeEnvironment();
        // A file next to the export folder, which the folder must not serve.
        new Exports(dir.toFile()).writeTemplate("ruin_a", structure(3, 2, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        exports.writeTemplate("ruin_a", structure(3, 2, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        exports.writeSidecar("ruin_a", new Declarations(0, VolumeSet.empty(), Collections.singletonList(new Marker("loot", 1, 0, 1, 2)),
                Collections.singletonList(new AccessVolume(Box.between(1, 1, 0, 1, 1, 0), VolumeSet.empty())), VolumeSet.empty(),
                VolumeSet.empty(), VolumeSet.empty()));
        DefinitionRegistry.TemplateCheck ok = DefinitionRegistry.checkTemplate(Exports.id("ruin_a"), exports.files(), game);
        assertEquals(new ArrayList<String>(), ok.problems);
        assertNotNull(ok.template);
        assertEquals("loot", ok.template.declarations().markers().get(0).name());
        assertEquals(Box.between(1, 1, 0, 1, 1, 0), ok.template.declarations().access().get(0).route());

        // An access volume outside the template is named.
        exports.writeSidecar("ruin_a", new Declarations(0, VolumeSet.empty(), Collections.<Marker>emptyList(),
                Collections.singletonList(new AccessVolume(Box.between(1, 1, 0, 1, 1, 5), VolumeSet.empty())), VolumeSet.empty(),
                VolumeSet.empty(), VolumeSet.empty()));
        DefinitionRegistry.TemplateCheck bad = DefinitionRegistry.checkTemplate(Exports.id("ruin_a"), exports.files(), game);
        assertNull(bad.template);
        assertEquals(1, bad.problems.size());
        assertTrue(bad.problems.get(0).contains("access route " + Box.between(1, 1, 0, 1, 1, 5) + " is outside the template"), bad.problems.get(0));

        // The export folder serves its own files and nothing else.
        assertNull(exports.files().open(new ResourceLocation("minecraft:ruin_a"), ".nbt"));
        assertNull(exports.files().open(new ResourceLocation("exports:../ruin_a"), ".nbt"));
        assertNull(exports.files().open(new ResourceLocation("exports:missing"), ".nbt"));

        exports.writeInfo("ruin_a", new Exports.CaptureInfo(100, 64, -20, 3, 2, 3, -1));
        Exports.CaptureInfo info = exports.readInfo("ruin_a");
        assertNotNull(info);
        assertArrayEquals(new int[] {100, 64, -20}, new int[] {info.originX, info.originY, info.originZ});
        assertEquals(Box.between(0, 0, 0, 2, 1, 2), info.size);
        assertEquals(-1, info.dimension);
        Files.write(exports.info("ruin_a").toPath(), "not json".getBytes(StandardCharsets.UTF_8));
        assertNull(exports.readInfo("ruin_a"));
        assertNull(exports.readInfo("missing"));

        // An export wider than the size limit is refused as registration would refuse it.
        exports.writeTemplate("wide", structure(129, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}, {128, 0, 0, 0}}));
        DefinitionRegistry.TemplateCheck wide = DefinitionRegistry.checkTemplate(Exports.id("wide"), exports.files(), game);
        assertNull(wide.template);
        assertTrue(wide.problems.get(0).contains("129 by 1 columns"), wide.problems.toString());
    }

    // Pack templates.

    /** A folder that does not exist, for tests without pack templates. */
    private static final PackTemplates NO_PACK = new PackTemplates(new File("no-such-folder"));

    private static void write(Path file, NBTTagCompound nbt) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            CompressedStreamTools.writeCompressed(nbt, out);
        }
    }

    private static StructureType packType(PackTemplates packs, FakeEnvironment env, StructureTypeSpec spec, RecordingReport report) {
        DefinitionRegistry registry = new DefinitionRegistry(report);
        registry.register(new ResourceLocation("test:type"), spec);
        registry.closeAndLoad(env, env, packs);
        return registry.get(new ResourceLocation("test:type"));
    }

    private static StructureTypeSpec pack(String id) {
        return StructureTypeSpec.builder().packTemplate(new ResourceLocation(id)).onlyOnRequest().build();
    }

    @Test
    void aPackTemplateIsReadFromItsFolderWithItsDeclarations(@TempDir Path dir) throws IOException {
        PackTemplates packs = PackTemplates.inConfigFolder(dir.toFile());
        Path folder = dir.resolve("structureabstractions/templates/origin/houses");
        write(folder.resolve("oak.nbt"), structure(5, 3, 7, new String[] {"minecraft:planks"}, new int[][] {{0, 0, 0, 0}}));
        Files.write(folder.resolve("oak.sa.json"), "{\"markers\": [{\"name\": \"spawn\", \"pos\": [2,1,6], \"facing\": \"east\"}]}"
                .getBytes(StandardCharsets.UTF_8));
        RecordingReport report = new RecordingReport();
        StructureType type = packType(packs, new FakeEnvironment(), pack("origin:houses/oak"), report);
        assertTrue(type.enabled(), type.disabledReasons().toString());
        assertEquals(7, type.templates().get(0).sizeZ());
        assertEquals("spawn", type.templates().get(0).declarations().markers().get(0).name());
        assertEquals(new ResourceLocation("origin:houses/oak"), type.templates().get(0).id());
    }

    @Test
    void aMissingOrBrokenPackTemplateDisablesItsTypeAndNamesTheFile(@TempDir Path dir) throws IOException {
        PackTemplates packs = new PackTemplates(dir.toFile());
        RecordingReport report = new RecordingReport();
        StructureType missing = packType(packs, new FakeEnvironment(), pack("origin:oak"), report);
        assertFalse(missing.enabled());
        String file = dir.resolve("origin").resolve("oak.nbt").toFile().getAbsolutePath();
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:type is disabled") && w.contains(file)), report.warns.toString());

        Files.createDirectories(dir.resolve("origin"));
        Files.write(dir.resolve("origin/oak.nbt"), "not a structure".getBytes(StandardCharsets.UTF_8));
        String unreadable = packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()).disabledReasons().get(0);
        assertTrue(unreadable.contains("cannot be read") && unreadable.contains(file), unreadable);

        // The checks of a template in a jar hold here too.
        write(dir.resolve("origin/oak.nbt"), structure(129, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}, {128, 0, 0, 0}}));
        String wide = packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()).disabledReasons().get(0);
        assertTrue(wide.contains("129 by 1") && wide.contains(file), wide);
    }

    @Test
    void everyReasonOfAPackTemplateNamesTheFileToPutRight(@TempDir Path dir) throws IOException {
        PackTemplates packs = new PackTemplates(dir.toFile());
        String file = dir.resolve("origin").resolve("oak.nbt").toFile().getAbsolutePath();
        String sidecar = dir.resolve("origin").resolve("oak.sa.json").toFile().getAbsolutePath();
        write(dir.resolve("origin/oak.nbt"), structure(3, 20, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        StructureTypeSpec low = StructureTypeSpec.builder().packTemplate(new ResourceLocation("origin:oak")).underground(10, 20).onlyOnRequest().build();
        assertOnlyReason(packType(packs, new FakeEnvironment(), low, new RecordingReport()), "does not fit underground range", file);

        Files.write(dir.resolve("origin/oak.sa.json"), "{\"markrs\": []}".getBytes(StandardCharsets.UTF_8));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "markrs", sidecar);
        Files.write(dir.resolve("origin/oak.sa.json"), "{\"ground_level\": 20}".getBytes(StandardCharsets.UTF_8));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "ground_level 20", sidecar);
        // Either file can be the one to change.
        String both = file + " or " + sidecar;
        Files.write(dir.resolve("origin/oak.sa.json"), "{\"preserve\": [[[0,0,0],[0,0,0]]]}".getBytes(StandardCharsets.UTF_8));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "preserve space", both);
        Files.delete(dir.resolve("origin/oak.sa.json"));
        write(dir.resolve("origin/oak.nbt"), structure(129, 1, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}, {128, 0, 0, 0}}));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "129 by 1", both);

        // The container is in the structure file, the marker beside it is right.
        NBTTagCompound full = structure(3, 1, 3, new String[] {"minecraft:chest"}, new int[][] {{0, 0, 0, 0}});
        NBTTagCompound loot = new NBTTagCompound();
        loot.setString("LootTable", "minecraft:chests/simple_dungeon");
        full.getTagList("blocks", 10).getCompoundTagAt(0).setTag("nbt", loot);
        write(dir.resolve("origin/oak.nbt"), full);
        Files.write(dir.resolve("origin/oak.sa.json"), "{\"markers\": [{\"name\": \"loot\", \"pos\": [0,0,0], \"facing\": \"east\"}]}".getBytes(StandardCharsets.UTF_8));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "container with content", file);
        Files.delete(dir.resolve("origin/oak.sa.json"));

        write(dir.resolve("origin/oak.nbt"), structure(3, 1, 3, new String[] {"boom:block"}, new int[][] {{0, 0, 0, 0}}));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "a broken block from another mod", file);
        write(dir.resolve("origin/oak.nbt"), structure(3, 1, 3, new String[] {"other:block"}, new int[][] {{0, 0, 0, 0}}));
        assertOnlyReason(packType(packs, new FakeEnvironment(), pack("origin:oak"), new RecordingReport()), "needs block other:block", file);
    }

    private static void assertOnlyReason(StructureType type, String text, String file) {
        assertEquals(1, type.disabledReasons().size(), type.disabledReasons().toString());
        String reason = type.disabledReasons().get(0);
        assertTrue(reason.contains(text) && reason.contains("(" + file + ")"), reason);
    }

    @Test
    void aListLengthThatNoMemoryCanHoldDisablesOnlyItsType() throws IOException {
        FakeEnvironment env = new FakeEnvironment();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(9);
            out.writeUTF("blocks");
            out.writeByte(10);
            out.writeInt(Integer.MAX_VALUE);
        }
        env.raw("assets/test/structures/bad.nbt", raw.toByteArray());
        env.template("test:good", structure(3, 1, 3, new String[] {"minecraft:stonebrick"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        registry.register(new ResourceLocation("test:bad"), StructureTypeSpec.builder().template(new ResourceLocation("test:bad")).chance(0.1).build());
        registry.register(new ResourceLocation("test:good"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(0.1).build());
        registry.closeAndLoad(env, env, NO_PACK);
        assertTrue(registry.get(new ResourceLocation("test:bad")).disabledReasons().get(0).contains("cannot be read: java.io.EOFException"));
        assertTrue(registry.get(new ResourceLocation("test:good")).enabled());
    }

    /** Every single wrong bit in a structure file or its sidecar gives an answer: usable or a list of problems, never an error. */
    @Test
    void noWrongBitInAFileStopsTheLoading() throws IOException {
        FakeEnvironment env = new FakeEnvironment();
        env.sidecar("test:a", "{\"ground_level\": 1, \"markers\": [{\"name\": \"spawn\", \"pos\": [2,1,1], \"facing\": \"east\"}], \"clear\": [[[0,1,0],[2,1,2]]]}");
        NBTTagCompound nbt = structure(3, 2, 3, new String[] {"minecraft:stone", "minecraft:chest"}, new int[][] {{0, 0, 0, 0}, {1, 0, 1, 1}});
        env.template("test:a", nbt);
        ResourceLocation id = new ResourceLocation("test:a");
        assertEquals(Collections.emptyList(), DefinitionRegistry.checkTemplate(id, env, env).problems, "control");
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        CompressedStreamTools.write(nbt, new DataOutputStream(plain));
        byte[] structure = plain.toByteArray();
        int refused = 0;
        for (int bit = 0; bit < structure.length * 8; bit++) {
            byte[] wrong = structure.clone();
            wrong[bit >> 3] ^= 1 << (bit & 7);
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            try (OutputStream out = new GZIPOutputStream(packed)) {
                out.write(wrong);
            }
            env.raw("assets/test/structures/a.nbt", packed.toByteArray());
            refused += DefinitionRegistry.checkTemplate(id, env, env).problems.isEmpty() ? 0 : 1;
        }
        assertTrue(refused > structure.length, "most wrong bits are noticed: " + refused + " of " + structure.length * 8);
        env.template("test:a", nbt);
        byte[] sidecar = env.files.get("assets/test/structures/a.sa.json");
        for (int bit = 0; bit < sidecar.length * 8; bit++) {
            byte[] wrong = sidecar.clone();
            wrong[bit >> 3] ^= 1 << (bit & 7);
            env.raw("assets/test/structures/a.sa.json", wrong);
            assertNotNull(DefinitionRegistry.checkTemplate(id, env, env).problems);
        }
    }

    @Test
    void aNameThatCouldLeaveTheTemplateFolderIsRefusedAndNothingIsRead(@TempDir Path dir) throws IOException {
        Path folder = dir.resolve("templates");
        write(folder.resolve("pack/ok.nbt"), structure(1, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        write(dir.resolve("outside.nbt"), structure(1, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        PackTemplates packs = new PackTemplates(folder.toFile());
        for (String name : new String[] {"pack:../../outside", "pack:x/../../../outside", "..:outside", "pack:./ok", "pack:", "pack:/ok", "pack:ok/", "pack:b//ok", "pack:.../ok",
                "pack:b\\ok", "pack:c:/ok", "pack:ok ", "pack:ok*", "pack:ok:stream", "pack:ok.", "pack:b./ok", "pack.:ok"}) {
            ResourceLocation id = new ResourceLocation(name);
            assertNotNull(PackTemplates.nameProblem(id), name);
            assertThrows(IOException.class, () -> packs.open(id, TemplateFiles.STRUCTURE), name);
            StructureType type = packType(packs, new FakeEnvironment(), StructureTypeSpec.builder().packTemplate(id).onlyOnRequest().build(),
                    new RecordingReport());
            assertEquals(Collections.singletonList(PackTemplates.nameProblem(id)), type.disabledReasons(), "the name is the only reason, and no file is tried");
        }
        for (String name : new String[] {"pack:ok", "pack:b/ok.v2", "my-pack:x_1/.hidden"}) {
            assertNull(PackTemplates.nameProblem(new ResourceLocation(name)), name);
        }
    }

    @Test
    void aModCanReadWhetherATypeIsEnabledAndItsMarkersWithoutAWorld(@TempDir Path dir) throws IOException {
        write(dir.resolve("origin/oak.nbt"), structure(5, 3, 7, new String[] {"minecraft:planks"}, new int[][] {{0, 0, 0, 0}}));
        Files.write(dir.resolve("origin/oak.sa.json"), "{\"markers\": [{\"name\": \"spawn\", \"pos\": [2,1,6], \"facing\": \"east\"}]}"
                .getBytes(StandardCharsets.UTF_8));
        RecordingReport report = new RecordingReport();
        DefinitionRegistry registry = new DefinitionRegistry(report);
        registry.register(new ResourceLocation("test:good"), pack("origin:oak"));
        registry.register(new ResourceLocation("test:bad"), pack("origin:missing"));
        write(dir.resolve("origin/huge.nbt"), structure(128, 60, 128, new String[] {"minecraft:planks"}, new int[][] {{0, 0, 0, 0}}));
        Files.write(dir.resolve("origin/huge.sa.json"), "{\"clear\": [[[0,1,0],[127,40,127]]]}".getBytes(StandardCharsets.UTF_8));
        registry.register(new ResourceLocation("test:huge"), pack("origin:huge"));
        registry.closeAndLoad(new FakeEnvironment(), new FakeEnvironment(), new PackTemplates(dir.toFile()));
        RequestService api = new RequestService(registry, null, new ServerRunRules(null, null, null), null, null);

        TypeStatus good = api.typeStatus(new ResourceLocation("test:good"));
        assertEquals(TypeStatus.State.ENABLED, good.state());
        assertTrue(good.reasons().isEmpty());
        Map<ResourceLocation, List<MarkerPosition>> markers = api.templateMarkers(new ResourceLocation("test:good"));
        assertEquals(Collections.singleton(new ResourceLocation("origin:oak")), markers.keySet());
        assertEquals("[spawn at 2 1 6 facing east]", markers.get(new ResourceLocation("origin:oak")).toString());

        assertNull(good.tooBigForRequest());
        assertEquals(StructureTypeSpec.PlacementMode.SURFACE, good.kind());
        assertNull(api.typeStatus(new ResourceLocation("test:none")).kind());
        TypeStatus huge = api.typeStatus(new ResourceLocation("test:huge"));
        assertEquals(TypeStatus.State.ENABLED, huge.state(), huge.toString());
        assertTrue(huge.tooBigForRequest().contains("origin:huge writes 655,361 blocks"), huge.tooBigForRequest());

        TypeStatus bad = api.typeStatus(new ResourceLocation("test:bad"));
        assertEquals(TypeStatus.State.DISABLED, bad.state());
        assertEquals(1, bad.reasons().size());
        assertTrue(report.warns.stream().anyMatch(w -> w.contains("test:bad") && w.contains(bad.reasons().get(0))), "the log has the same reason");
        assertTrue(api.templateMarkers(new ResourceLocation("test:bad")).isEmpty());

        assertEquals(TypeStatus.State.NOT_REGISTERED, api.typeStatus(new ResourceLocation("test:none")).state());
        assertEquals(TypeStatus.State.NOT_REGISTERED, api.typeStatus(null).state());
        assertTrue(api.templateMarkers(new ResourceLocation("test:none")).isEmpty());
    }

    /** A link to a folder: a symbolic link, or a junction where Windows does not allow one. */
    private static void linkFolder(Path link, Path target) throws IOException, InterruptedException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException e) {
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).start().waitFor(), "no link made: " + e);
        }
    }

    @Test
    void aLinkThatLeadsOutOfTheTemplateFolderIsNotFollowed(@TempDir Path dir) throws Exception {
        NBTTagCompound nbt = structure(1, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}});
        write(dir.resolve("elsewhere/a.nbt"), nbt);
        write(dir.resolve("templates/inside/a.nbt"), nbt);
        Path out = dir.resolve("templates/out");
        linkFolder(out, dir.resolve("elsewhere"));
        Path whole = dir.resolve("linked");
        linkFolder(whole, dir.resolve("templates"));
        try {
            assertTrue(Files.isRegularFile(out.resolve("a.nbt")), "the link works");
            PackTemplates packs = new PackTemplates(dir.resolve("templates").toFile());
            StructureType type = packType(packs, new FakeEnvironment(), pack("out:a"), new RecordingReport());
            assertFalse(type.enabled());
            assertTrue(type.disabledReasons().get(0).contains("leads out of the template folder"), type.disabledReasons().toString());
            // A pack maker can keep the whole folder somewhere else.
            assertTrue(packType(new PackTemplates(whole.toFile()), new FakeEnvironment(), pack("inside:a"), new RecordingReport()).enabled());
        } finally {
            Files.delete(out);
            Files.delete(whole);
        }
    }

    @Test
    void oneNameForAJarTemplateAndAPackTemplateDisablesTheType(@TempDir Path dir) throws IOException {
        FakeEnvironment env = new FakeEnvironment();
        NBTTagCompound nbt = structure(1, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}});
        env.template("test:a", nbt);
        write(dir.resolve("test/a.nbt"), nbt);
        ResourceLocation id = new ResourceLocation("test:a");
        StructureType type = packType(new PackTemplates(dir.toFile()), env, StructureTypeSpec.builder().template(id).packTemplate(id).onlyOnRequest().build(),
                new RecordingReport());
        assertFalse(type.enabled());
        assertTrue(type.disabledReasons().get(0).contains("both"), type.disabledReasons().toString());
    }

    @Test
    void aPackFileReplacedWhileTheGameRunsChangesOnlyWhatValidateSays(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("origin/oak.nbt");
        write(file, structure(3, 1, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry registry = new DefinitionRegistry(new RecordingReport());
        ResourceLocation id = new ResourceLocation("test:type");
        registry.register(id, pack("origin:oak"));
        registry.closeAndLoad(new FakeEnvironment(), new FakeEnvironment(), new PackTemplates(dir.toFile()));
        write(file, structure(129, 1, 3, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}, {128, 0, 2, 0}}));
        assertTrue(registry.validate(id, null).problems.get(0).contains("129 by 3"));
        assertTrue(registry.get(id).enabled());
        assertEquals(3, registry.get(id).templates().get(0).sizeX());
    }

    @Test
    void validatingATypeChecksItAgainAndChangesNothing() {
        RecordingReport report = new RecordingReport();
        FakeEnvironment env = new FakeEnvironment();
        env.template("test:good", structure(2, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        DefinitionRegistry r = new DefinitionRegistry(report);
        // Chance 0 makes the registry report an INFO line, which validate must keep to itself.
        r.register(new ResourceLocation("test:good"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(0).build());
        r.register(new ResourceLocation("test:bad"), StructureTypeSpec.builder().template(new ResourceLocation("test:missing")).build());
        r.register(new ResourceLocation("test:odd"), StructureTypeSpec.builder().template(new ResourceLocation("test:good")).chance(2).build());
        r.closeAndLoad(env, env, NO_PACK);
        StructureType badAsLoaded = r.get(new ResourceLocation("test:bad"));
        int warns = report.warns.size();
        int infos = report.infos.size();

        DefinitionRegistry.TypeCheck good = r.validate(new ResourceLocation("test:good"), null);
        assertEquals(new ArrayList<String>(), good.problems);
        assertTrue(good.warnings.get(0).contains("chance 0"), good.warnings.toString());
        List<String> problems = r.validate(new ResourceLocation("test:bad"), null).problems;
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("not found"), problems.get(0));
        assertEquals(Collections.singletonList("chance 2.0 is outside 0 to 1"), r.validate(new ResourceLocation("test:odd"), null).problems);
        assertNull(r.validate(new ResourceLocation("test:none"), null));
        assertEquals(warns, report.warns.size(), "validate reports nothing through the registry's own report");
        assertEquals(infos, report.infos.size());

        // A template added after loading is checked as it is now; the registered type stays as loaded.
        env.template("test:missing", structure(2, 1, 1, new String[] {"minecraft:stone"}, new int[][] {{0, 0, 0, 0}}));
        assertEquals(new ArrayList<String>(), r.validate(new ResourceLocation("test:bad"), null).problems);
        assertSame(badAsLoaded, r.get(new ResourceLocation("test:bad")));
        assertFalse(r.get(new ResourceLocation("test:bad")).enabled());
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
    private static final class FakeEnvironment implements DefinitionEnvironment, TemplateFiles {
        private final Map<String, byte[]> files = new HashMap<>();
        int lastDataVersion = -1;

        void template(String id, NBTTagCompound nbt) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                CompressedStreamTools.writeCompressed(nbt, out);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            files.put(place(new ResourceLocation(id), STRUCTURE), out.toByteArray());
        }

        void sidecar(String id, String json) {
            files.put(place(new ResourceLocation(id), SIDECAR), json.getBytes(StandardCharsets.UTF_8));
        }

        void raw(String path, byte[] bytes) {
            files.put(path, bytes);
        }

        @Override
        public InputStream open(ResourceLocation template, String ending) {
            byte[] bytes = files.get(place(template, ending));
            return bytes == null ? null : new ByteArrayInputStream(bytes);
        }

        @Override
        public String place(ResourceLocation template, String ending) {
            return new JarTemplates().place(template, ending);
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

        @Override
        public String dimensionType(int dimension) {
            return dimension == 0 ? "overworld" : dimension == -1 ? "the_nether" : dimension == 1 ? "the_end" : dimension == 7 ? "far" : null;
        }

        @Override
        public boolean dimensionTypeExists(String name) {
            return Arrays.asList("overworld", "the_nether", "the_end", "far").contains(name);
        }

        @Override
        public String lootTableProblem(ResourceLocation table, String json) {
            return null;
        }

        /** The game's creatures are there, those of "gone" are not. */
        @Override
        public CreatureKind creatureKind(ResourceLocation id) {
            return !id.getNamespace().equals("minecraft") ? CreatureKind.UNKNOWN
                    : id.getPath().equals("armor_stand") || id.getPath().equals("item_frame") ? CreatureKind.OTHER : CreatureKind.CREATURE;
        }
    }
}
