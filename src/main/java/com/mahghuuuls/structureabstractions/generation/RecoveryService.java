package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Looks after unfinished placements when a world loads. A placement whose structure type or
 * template is no longer registered is suspended at once with reason "missing definition"; one
 * line per missing type says its records are kept. Every other unfinished placement built in one
 * step waits until the chunks it spans are loaded, then the builder checks it and lets it go on or
 * suspends it. A placement built in parts is left to its parts: each is checked before it is
 * written, when its population area populates. Its built parts are not checked when a world
 * loads: a part is never written again, and each part writes only inside its own population
 * area, so a block changed in a built part is never overwritten.
 * A placement a mod requested never goes on by itself; those left unresolved are named in the log.
 * Completed placements are never looked at: recovery never rebuilds, refills or replaces them.
 */
public final class RecoveryService {

    /** Most unfinished placements checked at one server tick end. */
    private static final int CHECKS_PER_TICK = 4;

    private final DefinitionRegistry definitions;
    private final PlacementBuilder builder;
    private final DiagnosticLog log;
    private final Map<World, List<Long>> waiting = new HashMap<>();
    private final Set<ResourceLocation> reportedMissing = new HashSet<>();

    public RecoveryService(DefinitionRegistry definitions, PlacementBuilder builder, DiagnosticLog log) {
        this.definitions = definitions;
        this.builder = builder;
        this.log = log;
    }

    /** Called when a server world loads with readable records. */
    public void worldLoaded(World world, PlacementLedger ledger) {
        Map<ResourceLocation, Integer> missing = new HashMap<>();
        List<Long> queue = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (Placement p : ledger.all()) {
            if (p.request() != null && p.request().unresolved() && p.state() == PlacementState.SUSPENDED) {
                unresolved.add("#" + p.id() + " (key " + p.request().key() + ")");
            }
            Template template = definitions.template(p.structureType(), p.template());
            if (template == null) {
                missing.merge(p.structureType(), 1, Integer::sum);
                if (unfinished(p)) {
                    ledger.setState(p, PlacementState.SUSPENDED, "missing definition");
                }
            } else if (unfinished(p) && !p.builtInParts()) {
                // The builder checks the template's identity too; this only waits for the chunks.
                // A placement built in parts has each part checked before it is written, and an
                // unfinished requested placement was suspended as its record was opened.
                queue.add(p.id());
            }
        }
        for (Map.Entry<ResourceLocation, Integer> e : missing.entrySet()) {
            if (reportedMissing.add(e.getKey())) {
                log.missingDefinition(e.getKey(), e.getValue(), world.provider.getDimension());
            }
        }
        if (!unresolved.isEmpty()) {
            log.unresolvedRequests(world.provider.getDimension(), unresolved);
        }
        if (!queue.isEmpty()) {
            waiting.put(world, queue);
        }
    }

    /** Checks a few waiting placements whose chunks are loaded. Called at the end of each server tick. */
    public void tick(java.util.function.Function<World, PlacementLedger> ledgers) {
        int checked = 0;
        for (Iterator<Map.Entry<World, List<Long>>> worlds = waiting.entrySet().iterator(); worlds.hasNext() && checked < CHECKS_PER_TICK;) {
            Map.Entry<World, List<Long>> e = worlds.next();
            World world = e.getKey();
            PlacementLedger ledger = ledgers.apply(world);
            for (Iterator<Long> ids = e.getValue().iterator(); ids.hasNext() && checked < CHECKS_PER_TICK;) {
                Placement p = ledger == null ? null : ledger.get(ids.next());
                if (p == null || !unfinished(p) || p.builtInParts()) {
                    ids.remove();
                    continue;
                }
                Template template = definitions.template(p.structureType(), p.template());
                if (template == null) {
                    ids.remove();
                    continue;
                }
                Box all = template.view(p.libraryRotation()).extent().offset(p.anchorX(), p.anchorY(), p.anchorZ());
                if (!world.isAreaLoaded(new BlockPos(all.minX(), all.minY(), all.minZ()), new BlockPos(all.maxX(), all.maxY(), all.maxZ()))) {
                    continue;
                }
                ids.remove();
                checked++;
                builder.recover(world, ledger, p, definitions.get(p.structureType()), template);
            }
            if (e.getValue().isEmpty()) {
                worlds.remove();
            }
        }
    }

    /** Forgets a world that unloads; its waiting placements are looked at again when it loads. */
    public void forget(World world) {
        waiting.remove(world);
    }

    /** Forgets everything at the start of a server run. */
    public void reset() {
        waiting.clear();
        reportedMissing.clear();
    }

    private static boolean unfinished(Placement p) {
        return p.state() == PlacementState.APPROVED || p.state() == PlacementState.UNDER_CONSTRUCTION;
    }
}
