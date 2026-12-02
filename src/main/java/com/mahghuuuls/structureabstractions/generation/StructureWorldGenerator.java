package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;

/**
 * The library's hook into chunk population. For each registered structure type, in
 * registration order, it asks the planner to place the type in the chunk, or for a type built in
 * parts to decide the candidates that reach this population area; then the parts of planned
 * placements that lie in the area are built. An unexpected failure
 * of one type is logged once per server run and does not stop the others or the chunk. A
 * dimension whose saved placement data cannot be read gets no placements; that is reported once
 * when the world loads.
 */
public final class StructureWorldGenerator implements IWorldGenerator {

    private final DefinitionRegistry definitions;
    private final CandidatePlanner planner;
    private final DiagnosticLog log;
    private final PreviewTools previews;

    public StructureWorldGenerator(DefinitionRegistry definitions, CandidatePlanner planner, DiagnosticLog log, PreviewTools previews) {
        this.definitions = definitions;
        this.planner = planner;
        this.log = log;
        this.previews = previews;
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
        try {
            previews.measure(world, chunkX, chunkZ);
        } catch (RuntimeException e) {
            // The developer probe never stops placement or the chunk.
            log.probeFailure(chunkX, chunkZ, e);
        }
        List<StructureType> inParts = new ArrayList<>();
        for (StructureType type : definitions.types()) {
            if (type.builtInParts()) {
                inParts.add(type);
                continue;
            }
            try {
                planner.placeIn(world, ledger, chunkX, chunkZ, type);
            } catch (RuntimeException e) {
                log.generationFailure(type.id(), e);
            }
        }
        if (!inParts.isEmpty()) {
            try {
                planner.planIn(world, ledger, chunkX, chunkZ, inParts);
            } catch (RuntimeException e) {
                log.generationFailure(inParts.get(0).id(), e);
            }
        }
        // The parts of planned placements in this population area, those just approved included.
        planner.parts().buildIn(world, ledger, chunkX, chunkZ);
    }
}
