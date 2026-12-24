package com.mahghuuuls.structureabstractions.generation;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.WayIn;

/**
 * Underground: the structure space, a shell around it and a cover above it lie in solid ground
 * ({@link UndergroundFit}). It is never moved sideways and has no foundation.
 */
final class UndergroundMode extends SiteMode {

    static final UndergroundMode INSTANCE = new UndergroundMode();

    private UndergroundMode() {
    }

    @Override
    int around(StructureTypeSpec spec) {
        return spec.undergroundShell();
    }

    @Override
    int around(Placement placement) {
        return placement.planShell();
    }

    /** One step behind the longest way is read too, where it comes out. */
    @Override
    int reach(StructureTypeSpec spec) {
        return WaySearch.wanted(spec) ? Math.max(around(spec), WaySearch.longest(spec) + 1) : around(spec);
    }

    @Override
    Box columns(StructureTypeSpec spec, TemplateView view, int anchorX, int anchorZ) {
        Box all = super.columns(spec, view, anchorX, anchorZ);
        for (Box lane : WaySearch.columns(spec, view)) {
            all = all.union(lane.offset(anchorX, 0, anchorZ));
        }
        return all;
    }

    @Override
    Box columns(Placement p, TemplateView view) {
        Box own = super.columns(p, view);
        Box work = p.work().bounds();
        return work == null ? own : own.union(work);
    }

    private static int[] range(StructureTypeSpec spec, Template template) {
        return UndergroundFit.anchorRange(spec.undergroundMinY(), spec.undergroundMaxY(), template.sizeY());
    }

    @Override
    int heights(StructureTypeSpec spec, Template template) {
        int[] range = range(spec, template);
        return Math.max(0, range[1] - range[0] + 1);
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return range(spec, template)[0];
    }

    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        return fit(terrain, spot, area -> Collections.emptyList());
    }

    /**
     * Every height of the range is tried from the seeded start until the space, shell and cover hold and,
     * for a type that asks for one, a way leads in there.
     */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot, WaySearch.Taken taken) {
        StructureTypeSpec spec = spot.type.spec();
        // The rock under the space and shell only: a clear space or an entrance route further out is never read, so land that
        // cannot be read there refuses nothing.
        for (int[] chunk : cornersFirst(UndergroundFit.shellColumns(spot.spaceAtZero(), spec.undergroundShell()))) {
            FoundSpot unreadable = unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        int[] range = range(spec, spot.template);
        int highest = range[1];
        if (terrain.roofed()) {
            // Bedrock is solid too: the cover must end below the roof, or the roof would count as rock around the structure.
            highest = Math.min(highest, terrain.usableHeight() - spec.undergroundCover() - spot.template.sizeY());
            if (highest < range[0]) {
                return FoundSpot.refused(RejectionReason.INVALID, "in the range y " + spec.undergroundMinY() + " to " + spec.undergroundMaxY()
                        + " the structure and its cover do not fit below the roof of this dimension at y " + terrain.usableHeight());
            }
        }
        if (!WaySearch.wanted(spec)) {
            UndergroundFit.Result found = UndergroundFit.find(terrain::undergroundKind, spot.spaceAtZero(), range[0], highest, spot.heightStart,
                    spec.undergroundShell(), spec.undergroundCover());
            return found.fits() ? FoundSpot.at(found.anchorY) : FoundSpot.refused(found.reason, found.detail);
        }
        WaySearch ways = new WaySearch(terrain, spot, taken, range[0], highest);
        WaySearch.Way[] way = new WaySearch.Way[1];
        UndergroundFit.Result found = UndergroundFit.find(terrain::undergroundKind, spot.spaceAtZero(), range[0], highest, spot.heightStart,
                spec.undergroundShell(), spec.undergroundCover(), y -> {
                    way[0] = ways.at(y);
                    return way[0] != null || ways.unreadable() != null;
                });
        if (ways.unreadable() != null) {
            return ways.unreadable();
        }
        if (!found.fits()) {
            return FoundSpot.refused(found.reason, found.detail);
        }
        WayIn in = way[0].record;
        return FoundSpot.withWay(found.anchorY, WayDigging.work(terrain, in, way[0].dug, null), way[0].reserved(), in,
                spot.type.opened(spot.template, Collections.singletonList(in.door())));
    }

    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return piece.below;
    }

    /** A piece that reaches the top of the world: a village or temple piece down to its gap, or one that counts at every height. */
    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return piece.below.maxY() >= top;
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return piece.belowText();
    }

    /** The shell and cover too, so a corridor or room of a vanilla structure never opens into the rock around the space. */
    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        return PlacementLedger.vanillaSpace(candidate).union(VolumeSet.of(UndergroundFit.guarded(spot.spaceAtZero(), anchorY,
                spec.undergroundShell(), spec.undergroundCover())));
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        // Built in parts; the ground settings of the surface do not apply underground.
        return candidate.underground(type.spec().undergroundShell(), type.spec().undergroundCover());
    }

    @Override
    PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area) {
        String open = notSolid(terrain, placement, template, area);
        if (open != null) {
            return PartBuilder.Check.fail("ground changed", open);
        }
        WayIn way = placement.way();
        List<Box> dug = placement.work().dug();
        if (way == null || !WayDigging.in(way, dug, area)) {
            return PartBuilder.Check.pass();
        }
        String wrong = WayDigging.wrong(terrain, way.kind(), dug, area);
        return wrong == null ? PartBuilder.Check.work(WayDigging.work(terrain, way, dug, area)) : PartBuilder.Check.fail("ground changed", wrong);
    }

    /**
     * The first block of the placement's structure space, shell and cover inside the area's
     * columns that does not hold, or null. The space, shell and cover are those the placement was
     * approved with.
     */
    @Nullable
    private static String notSolid(Terrain terrain, Placement p, Template template, Box area) {
        List<Box> space = template.view(p.libraryRotation()).structureSpace().offset(p.anchorX(), 0, p.anchorZ()).boxes();
        for (Box g : UndergroundFit.guarded(space, p.anchorY(), p.planShell(), p.planCover())) {
            Box in = g.withinColumns(area);
            if (in == null) {
                continue;
            }
            for (int x = in.minX(); x <= in.maxX(); x++) {
                for (int z = in.minZ(); z <= in.maxZ(); z++) {
                    for (int y = in.minY(); y <= in.maxY(); y++) {
                        // Some mods set a trunk in place of the soil after the plan was made. Wood closes the rock as well as soil does;
                        // what a clear space or a tunnel cuts off from a tree stays in this rock (CutTrees).
                        if (!UndergroundFit.holds(terrain::undergroundKind, x, y, z) && !BlockKinds.treeWood(terrain.block(x, y, z))) {
                            return "the block at " + x + " " + y + " " + z + " is " + terrain.undergroundKind(x, y, z).name().toLowerCase(Locale.ROOT)
                                    + ", not solid ground";
                        }
                    }
                }
            }
        }
        return null;
    }
}
