package com.mahghuuuls.structureabstractions.generation;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.apache.logging.log4j.Logger;

import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;

/**
 * The library's hook into chunk population. For each registered structure type, in
 * registration order, it asks the planner to place the type in the chunk. An unexpected failure
 * of one type is logged once per server run and does not stop the others or the chunk. A
 * dimension whose saved placement data cannot be read gets no placements; that is reported once
 * when the world loads.
 */
public final class StructureWorldGenerator implements IWorldGenerator {

    private final DefinitionRegistry definitions;
    private final CandidatePlanner planner;
    private final Logger logger;
    private final Set<ResourceLocation> reportedFailures = new HashSet<>();

    public StructureWorldGenerator(DefinitionRegistry definitions, CandidatePlanner planner, Logger logger) {
        this.definitions = definitions;
        this.planner = planner;
        this.logger = logger;
    }

    /** Forgets which failures were already logged, so a new server run reports them again. */
    public void reset() {
        reportedFailures.clear();
    }

    @Override
    public void generate(Random random, int chunkX, int chunkZ, World world, IChunkGenerator chunkGenerator, IChunkProvider chunkProvider) {
        if (world.isRemote) {
            return;
        }
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            // Reported once when the world loaded; placement stays off in this dimension.
            return;
        }
        for (StructureType type : definitions.types()) {
            try {
                planner.placeIn(world, ledger, chunkX, chunkZ, type);
            } catch (RuntimeException e) {
                if (reportedFailures.add(type.id())) {
                    logger.error("Structure type " + type.id() + " failed during generation; later failures of this type are not logged", e);
                }
            }
        }
    }
}
