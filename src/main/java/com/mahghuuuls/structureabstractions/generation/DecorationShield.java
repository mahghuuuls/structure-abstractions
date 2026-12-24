package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.world.World;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.OreGenEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Keeps the game's dungeons, fossils and gravel veins out of underground, sky and island placements: from
 * its reservation on and while it holds its space, a chunk's dungeon, fossil or gravel vein is denied
 * when its reach ({@link FeatureShield#reach}) meets the placement ({@link #guards}): the game picks
 * the height of such a feature anywhere up to the top of the world, so the reach has every height.
 * A gravel vein is denied because it can put gravel over an open pocket in the shell of an
 * underground placement, which then no longer holds, or into the stone of a sky structure or an island; the
 * other ores are not denied. Lakes and springs are {@link FeatureShield}'s, for every placement built in
 * parts, those underground and on a floor below rock included. The shield asks the ledger only, loads nothing and holds no
 * state. Generators that do not post the Forge events are not covered.
 *
 * <p>In a dimension with a roof, as the Nether, fire, glowstone and magma are denied too, and
 * everything the shield denies is denied near every placement, one on the ground too.
 *
 * <p>It is registered on the terrain generation bus (population and decoration events) and on the
 * ore generation bus (gravel veins); each bus calls only the handlers of its own events.
 */
public final class DecorationShield {

    private final GenerationStats stats;

    public DecorationShield(GenerationStats stats) {
        this.stats = stats;
    }

    @SubscribeEvent
    public void onPopulate(PopulateChunkEvent.Populate event) {
        String feature = populateFeature(event.getType(), WorldTerrain.roofed(event.getWorld()));
        if (feature != null && event.getResult() != Event.Result.DENY && shielded(event.getWorld(), event.getChunkX(), event.getChunkZ())) {
            event.setResult(Event.Result.DENY);
            stats.decorationDenied(feature);
        }
    }

    @SubscribeEvent
    public void onDecorate(DecorateBiomeEvent.Decorate event) {
        String feature = decorateFeature(event.getType());
        if (feature != null && event.getResult() != Event.Result.DENY
                && shielded(event.getWorld(), event.getChunkPos().x, event.getChunkPos().z)) {
            event.setResult(Event.Result.DENY);
            stats.decorationDenied(feature);
        }
    }

    /** Gravel veins are posted with the ores, on the ore generation bus, at the chunk's corner. */
    @SubscribeEvent
    public void onOre(OreGenEvent.GenerateMinable event) {
        String feature = oreFeature(event.getType());
        if (feature != null && event.getResult() != Event.Result.DENY
                && shielded(event.getWorld(), event.getPos().getX() >> 4, event.getPos().getZ() >> 4)) {
            event.setResult(Event.Result.DENY);
            stats.decorationDenied(feature);
        }
    }

    /** The ore generation the shield denies: gravel veins only; null for every ore and other vein. */
    @Nullable
    static String oreFeature(OreGenEvent.GenerateMinable.EventType type) {
        return type == OreGenEvent.GenerateMinable.EventType.GRAVEL ? "gravel vein" : null;
    }

    /** The population features the shield denies: dungeons, and below a roof the fire, glowstone and magma of the Nether; null for any other (lakes and lava are {@link FeatureShield}'s). */
    @Nullable
    static String populateFeature(PopulateChunkEvent.Populate.EventType type, boolean roofed) {
        switch (type) {
            case DUNGEON:
                return "dungeon";
            case FIRE:
                return roofed ? "fire" : null;
            case GLOWSTONE:
                return roofed ? "glowstone" : null;
            case NETHER_MAGMA:
                return roofed ? "magma" : null;
            default:
                return null;
        }
    }

    /** The decoration features the shield denies: fossils; null for any other (springs are {@link FeatureShield}'s). */
    @Nullable
    static String decorateFeature(DecorateBiomeEvent.Decorate.EventType type) {
        return type == DecorateBiomeEvent.Decorate.EventType.FOSSIL ? "fossil" : null;
    }

    private static boolean shielded(World world, int chunkX, int chunkZ) {
        if (world.isRemote) {
            return false;
        }
        PlacementLedger ledger = Ledgers.of(world);
        return ledger != null && shielded(ledger, FeatureShield.reach(chunkX, chunkZ, world.getHeight()), WorldTerrain.roofed(world));
    }

    /** True when the reach meets an underground, sky, island or ship placement, or any in a dimension with a roof. */
    static boolean shielded(PlacementLedger ledger, Box reach, boolean roofed) {
        for (Placement p : near(ledger, reach)) {
            if ((roofed || p.mode() != StructureTypeSpec.PlacementMode.SURFACE) && guards(p, reach)) {
                return true;
            }
        }
        return false;
    }

    /** How far from its nearest block the rectangle of a structure on a floor is looked for: the widest template, so every open corner is found. */
    private static final int OPEN_CORNER = 128;

    /**
     * True when one of the blocks is ground a placement counts on, which a mod that shapes its land
     * after the decision may not change: what {@link #guards} keeps decoration out of, and for a
     * structure on a floor or below a ceiling its whole rectangle, as far up and down as its ground
     * was allowed to differ, because every column of it is asked again before each part. Above a
     * structure on a floor every height counts: a ledge that turns into gravel would fall on it.
     */
    public static boolean holds(World world, Box blocks) {
        if (world.isRemote) {
            return false;
        }
        PlacementLedger ledger = Ledgers.of(world);
        return ledger != null && holds(ledger, blocks);
    }

    static boolean holds(PlacementLedger ledger, Box blocks) {
        for (Placement p : near(ledger, blocks, OPEN_CORNER)) {
            if (guards(p, blocks) || (besideRock(p) && rectangle(p).intersects(blocks))) {
                return true;
            }
        }
        return false;
    }

    private static Box rectangle(Placement p) {
        Box all = p.everything().bounds();
        int off = p.planGroundVariation() + IN_A_CAVE;
        int top = p.mode() == StructureTypeSpec.PlacementMode.CEILING ? all.maxY() + off : ChunkSummary.HEIGHT - 1;
        return Box.between(all.minX() - IN_A_CAVE, all.minY() - off, all.minZ() - IN_A_CAVE, all.maxX() + IN_A_CAVE, top, all.maxZ() + IN_A_CAVE);
    }

    /** True for a structure in a cave, on a floor below rock or below a ceiling. */
    private static boolean besideRock(Placement p) {
        return p.mode() == StructureTypeSpec.PlacementMode.CAVE_FLOOR || p.mode() == StructureTypeSpec.PlacementMode.CEILING
                || (p.mode() == StructureTypeSpec.PlacementMode.SURFACE && p.noSkyLight());
    }

    /**
     * The placements holding space near the box, asked wide enough and at every height that every
     * underground placement whose shell or cover meets it is among them; {@link #guards} decides.
     */
    static List<Placement> near(PlacementLedger ledger, Box box) {
        return near(ledger, box, IN_A_CAVE);
    }

    private static List<Placement> near(PlacementLedger ledger, Box box, int atLeast) {
        int around = Math.max(ledger.widestShell(), atLeast);
        return ledger.holdingIn(Box.between(box.minX() - around, 0, box.minZ() - around, box.maxX() + around, ChunkSummary.HEIGHT - 1,
                box.maxZ() + around));
    }

    /** The blocks beside a structure in a cave or below a roof that are kept free of liquids too. */
    private static final int IN_A_CAVE = 1;

    /**
     * True when the box meets what decoration is kept out of: for an underground placement its
     * structure space, shell and cover, as approved, and the way that leads in, otherwise everything it holds, with the blocks
     * beside it for a structure in a cave or below a roof.
     */
    static boolean guards(Placement p, Box box) {
        if (besideRock(p)) {
            return p.everything().intersects(Box.between(box.minX() - IN_A_CAVE, box.minY() - IN_A_CAVE, box.minZ() - IN_A_CAVE,
                    box.maxX() + IN_A_CAVE, box.maxY() + IN_A_CAVE, box.maxZ() + IN_A_CAVE));
        }
        if (p.mode() != StructureTypeSpec.PlacementMode.UNDERGROUND) {
            return p.everything().intersects(box);
        }
        List<Box> spaceAtZero = new ArrayList<>();
        for (Box b : p.structureSpace().boxes()) {
            spaceAtZero.add(b.offset(0, -p.anchorY(), 0));
        }
        for (Box g : UndergroundFit.guarded(spaceAtZero, p.anchorY(), p.planShell(), p.planCover())) {
            if (g.intersects(box)) {
                return true;
            }
        }
        return p.way() != null && p.terrainChangeSpace().intersects(box);
    }
}
