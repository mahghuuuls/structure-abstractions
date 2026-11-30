package com.mahghuuuls.structureabstractions.integration.ancientwarfare;

import java.util.Collections;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.shadowmage.ancientwarfare.structure.template.StructureTemplate;
import net.shadowmage.ancientwarfare.structure.template.build.StructureBB;
import net.shadowmage.ancientwarfare.structure.town.TownBoundingArea;
import net.shadowmage.ancientwarfare.structure.town.TownTemplate;

/** What the Ancient Warfare 2 Mixins call. The Mixins only forward; the translation to the gate is here. */
public final class AncientWarfareHooks {

    private AncientWarfareHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(AncientWarfareAdapter.ID);
    }

    /**
     * Called when Ancient Warfare 2 has chosen, placed and validated a structure, before it
     * records or builds it. Returns true when the structure must not generate.
     */
    public static boolean cancelStructure(World world, BlockPos pos, EnumFacing face, StructureTemplate template) {
        return AdapterHook.cancel(world, AncientWarfareAdapter.ID,
                () -> "structure " + template.name + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ(),
                () -> {
                    StructureBB bb = new StructureBB(pos, face, template.getSize(), template.getOffset());
                    Box box = Box.between(bb.min.getX(), bb.min.getY(), bb.min.getZ(), bb.max.getX(), bb.max.getY(), bb.max.getZ());
                    return new AdapterHook.Request(AncientWarfareEnvelope.structureKey(template.name, pos.getX(), pos.getY(), pos.getZ()),
                            AncientWarfareEnvelope.structure(box, template.getValidationSettings().getBorderSize()), Collections.emptyList());
                });
    }

    /**
     * Called when world generation has chosen a town's area and template, before Ancient Warfare 2
     * records and builds it. Returns true when the town must not generate.
     */
    public static boolean cancelTown(World world, TownBoundingArea area, TownTemplate template) {
        return AdapterHook.cancel(world, AncientWarfareAdapter.ID,
                () -> "town " + template.getTownTypeName() + " at " + area.getCenterX() + " " + area.getCenterZ(),
                () -> {
                    Box exterior = Box.between(area.getExteriorMinX(), area.getMinY(), area.getExteriorMinZ(),
                            area.getExteriorMaxX(), area.getMaxY(), area.getExteriorMaxZ());
                    return new AdapterHook.Request(AncientWarfareEnvelope.townKey(area.getCenterX(), area.getCenterZ()),
                            AncientWarfareEnvelope.town(exterior), Collections.emptyList());
                });
    }
}
