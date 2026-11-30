package com.mahghuuuls.structureabstractions.integration.recurrentcomplex;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import ivorius.reccomplex.RCConfig;
import ivorius.reccomplex.world.gen.feature.decoration.RCBiomeDecorator;
import ivorius.reccomplex.world.gen.feature.structure.Structure;
import ivorius.reccomplex.world.gen.feature.structure.StructureRegistry;
import ivorius.reccomplex.world.gen.feature.structure.generic.GenericStructure;
import ivorius.reccomplex.world.gen.feature.structure.generic.generation.GenerationType;
import ivorius.reccomplex.world.gen.feature.structure.generic.generation.SaplingGeneration;
import ivorius.reccomplex.world.gen.feature.structure.generic.generation.VanillaDecorationGeneration;
import ivorius.reccomplex.world.gen.feature.structure.generic.transformers.Transformer;
import ivorius.reccomplex.world.gen.feature.structure.generic.transformers.TransformerAbstractCloud;
import ivorius.reccomplex.world.gen.feature.structure.generic.transformers.TransformerMulti;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;

/** What the Recurrent Complex event handlers call. The translation to the gate is here. */
public final class RecurrentComplexHooks {

    /** The vanilla nature Recurrent Complex grows its own features in place of. */
    private static final Set<RCBiomeDecorator.DecorationType> NATURE = EnumSet.of(RCBiomeDecorator.DecorationType.TREE,
            RCBiomeDecorator.DecorationType.BIG_SHROOM, RCBiomeDecorator.DecorationType.CACTUS);

    private RecurrentComplexHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(RecurrentComplexAdapter.ID);
    }

    /**
     * Called when Recurrent Complex suggests a structure, before its first block. Returns true
     * when it must not generate. A tree, big mushroom or cactus it grows is only checked, as a
     * vanilla one would be, and never recorded.
     */
    public static boolean cancel(World world, String name, StructureBoundingBox box) {
        return AdapterHook.cancel(world, RecurrentComplexAdapter.ID, () -> input(name, box), () -> request(name, box));
    }

    /**
     * Called when Recurrent Complex starts a structure for the first time. A structure that was
     * suggested gets its saved answer; a static or child structure, which Recurrent Complex builds
     * without suggesting it, is recorded.
     */
    public static void record(World world, String name, StructureBoundingBox box) {
        AdapterHook.record(world, RecurrentComplexAdapter.ID, () -> input(name, box), () -> request(name, box));
    }

    private static String input(String name, StructureBoundingBox box) {
        return "structure " + name + " at " + box.minX + " " + box.minY + " " + box.minZ;
    }

    private static AdapterHook.Request request(String name, StructureBoundingBox box) {
        Structure<?> structure = StructureRegistry.INSTANCE.get(name);
        String key = RecurrentComplexEnvelope.key(name, box.minX, box.minY, box.minZ);
        int reach = reach(structure);
        if (nature(structure)) {
            return AdapterHook.Request.checkOnly(key, RecurrentComplexEnvelope.small(box.minX, box.minZ, box.maxX, box.maxZ, reach));
        }
        return new AdapterHook.Request(key, RecurrentComplexEnvelope.of(box.minX, box.minZ, box.maxX, box.maxZ, reach), Collections.emptyList());
    }

    /**
     * True when every way the structure generates is in place of vanilla nature (a tree, a big
     * mushroom, a cactus) or from a sapling.
     */
    static boolean nature(Structure<?> structure) {
        if (structure == null) {
            return false;
        }
        List<GenerationType> types = structure.generationTypes(GenerationType.class);
        if (types.isEmpty()) {
            return false;
        }
        for (GenerationType type : types) {
            boolean grown = type instanceof SaplingGeneration
                    || type instanceof VanillaDecorationGeneration && NATURE.contains(((VanillaDecorationGeneration) type).type);
            if (!grown) {
                return false;
            }
        }
        return true;
    }

    /**
     * The structure's reach: the farthest any of its cloud transformers, or of the configured
     * transformers Recurrent Complex adds to every structure, can write past its blocks.
     */
    static int reach(Structure<?> structure) {
        if (!(structure instanceof GenericStructure)) {
            return RecurrentComplexEnvelope.UNKNOWN_REACH;
        }
        return Math.max(reach(((GenericStructure) structure).transformer), reach(RCConfig.getUniversalTransformer()));
    }

    private static int reach(TransformerMulti multi) {
        int reach = 0;
        if (multi == null) {
            return reach;
        }
        List<Transformer> transformers = multi.getTransformers();
        for (Transformer t : transformers) {
            if (t instanceof TransformerMulti) {
                reach = Math.max(reach, reach((TransformerMulti) t));
            } else if (t instanceof TransformerAbstractCloud) {
                TransformerAbstractCloud<?> cloud = (TransformerAbstractCloud<?>) t;
                reach = Math.max(reach, RecurrentComplexEnvelope.cloudReach(cloud.cloudExpansionDistance(), cloud.cloudExpansionRandomization()));
            }
        }
        return reach;
    }
}
