package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerHandler;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.storage.loot.LootTableList;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MarkerHandoffTest {

    private static final BlockPos AT = new BlockPos(20, 60, -5);
    private static final MarkerHandler LOOT = context ->
            ((TileEntityChest) context.world().getTileEntity(context.pos())).setLootTable(LootTableList.CHESTS_SIMPLE_DUNGEON, 7);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static MarkerContext at(SmallWorld world) {
        return new MarkerContext(world, AT, EnumFacing.SOUTH, "loot", new ResourceLocation("test", "crypt"), 1);
    }

    /** A chunk with a chest that the game saved after it was built. */
    private static Chunk saved(SmallWorld world) {
        world.setBlockState(AT, Blocks.CHEST.getDefaultState(), 2);
        Chunk chunk = world.getChunk(1, -1);
        chunk.setModified(false);
        assertFalse(chunk.needsSaving(false));
        return chunk;
    }

    @Test
    void theGameSavesTheChestThatAHandlerFilledInAChunkSavedBefore() {
        SmallWorld world = new SmallWorld();
        Chunk chunk = saved(world);
        // What the game does alone: a loot table leaves the chunk as it was.
        LOOT.onMarker(at(world));
        assertFalse(chunk.needsSaving(true));
        MarkerHandoff.call(LOOT, at(world));
        assertTrue(chunk.needsSaving(false));
        assertTrue(world.getTileEntity(AT).writeToNBT(new NBTTagCompound()).hasKey("LootTable"));
    }

    /** A marker is handed off at once, or later when its chunk loads: both must save the chunk. */
    @Test
    void everyHandlerIsCalledThroughTheOneMethodThatSavesTheChunk() throws IOException {
        List<String> calls = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Paths.get("src", "main", "java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList())) {
                for (String line : Files.readAllLines(file)) {
                    if (line.contains(".onMarker(")) {
                        calls.add(file.getFileName() + ": " + line.trim());
                    }
                }
            }
        }
        assertEquals(Collections.singletonList("MarkerHandoff.java: handler.onMarker(context);"), calls);
    }

    @Test
    void theChunkIsSavedToWhenTheHandlerThrowsAndNoneIsLoadedForIt() {
        SmallWorld world = new SmallWorld();
        Chunk chunk = saved(world);
        assertThrows(IllegalStateException.class, () -> MarkerHandoff.call(c -> {
            LOOT.onMarker(c);
            throw new IllegalStateException("fails on purpose");
        }, at(world)));
        assertTrue(chunk.needsSaving(false));
        SmallWorld away = new SmallWorld();
        away.missing.add("1 -1");
        MarkerHandoff.call(c -> assertNotNull(c.world()), at(away));
        assertTrue(away.chunks.isEmpty());
    }
}
