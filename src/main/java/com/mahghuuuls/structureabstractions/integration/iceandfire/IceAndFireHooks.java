package com.mahghuuuls.structureabstractions.integration.iceandfire;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.github.alexthe666.iceandfire.entity.MyrmexHive;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;

/** What the Ice and Fire Mixins call. The Mixins only forward; the translation to the gate is here. */
public final class IceAndFireHooks {

    private IceAndFireHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(IceAndFireAdapter.ID);
    }

    /**
     * Before a dragon den's first block: returns true when it must not generate.
     *
     * @param generator the den generator, which names its kind (fire, ice or lightning)
     */
    public static boolean cancelDen(Object generator, World world, BlockPos pos) {
        String family = kind(generator, "Cave") + "_dragon_den";
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> family + " at " + text(pos),
                () -> new AdapterHook.Request(key(family, pos), IceAndFireEnvelope.den(pos.getX(), pos.getZ()), Collections.emptyList()));
    }

    /**
     * After a dragon roost chose its site, before its first block: returns true when it must not
     * generate.
     *
     * @param generator the roost generator, which names its kind
     */
    public static boolean cancelRoost(Object generator, World world, BlockPos site) {
        String family = kind(generator, "Roosts") + "_dragon_roost";
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> family + " at " + text(site),
                () -> new AdapterHook.Request(key(family, site), IceAndFireEnvelope.roost(site.getX(), site.getZ()), Collections.emptyList()));
    }

    /** After a hydra cave's site check, before its first block: returns true when it must not generate. */
    public static boolean cancelHydraCave(World world, BlockPos pos) {
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> "hydra_cave at " + text(pos),
                () -> new AdapterHook.Request(key("hydra_cave", pos), IceAndFireEnvelope.hydraCave(pos.getX(), pos.getZ()),
                        IceAndFireEnvelope.hydraDoorways(pos.getX(), pos.getZ())));
    }

    /** After a mausoleum chose its site, before its template is placed: returns true when it must not generate. */
    public static boolean cancelMausoleum(World world, BlockPos pos) {
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> "mausoleum at " + text(pos),
                () -> new AdapterHook.Request(key("mausoleum", pos), IceAndFireEnvelope.mausoleum(pos.getX(), pos.getZ()), Collections.emptyList()));
    }

    /**
     * Before a myrmex hive's first block: returns true when it must not generate. It is decided,
     * and recorded when it proceeds, on its largest possible extent, so its space is held while it
     * builds; {@link #builtHive} then replaces that with what it built.
     */
    public static boolean cancelHive(World world, BlockPos center) {
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> "myrmex_hive at " + text(center),
                () -> new AdapterHook.Request(key("myrmex_hive", center), IceAndFireEnvelope.hiveWorstCase(center.getX(), center.getZ()), Collections.emptyList()));
    }

    /** After a myrmex hive is built: its recorded envelope becomes the area around its center, rooms and entrances. */
    public static void builtHive(World world, BlockPos center, MyrmexHive hive) {
        AdapterHook.replace(world, IceAndFireAdapter.ID, () -> "myrmex_hive at " + text(center), () -> {
            if (hive == null) {
                return null;
            }
            List<int[]> points = new ArrayList<>();
            points.add(new int[] {center.getX(), center.getZ()});
            for (BlockPos p : hive.getAllRooms()) {
                points.add(new int[] {p.getX(), p.getZ()});
            }
            for (BlockPos p : hive.getEntrances().keySet()) {
                points.add(new int[] {p.getX(), p.getZ()});
            }
            for (BlockPos p : hive.getEntranceBottoms().keySet()) {
                points.add(new int[] {p.getX(), p.getZ()});
            }
            return new AdapterHook.Request(key("myrmex_hive", center), IceAndFireEnvelope.hiveBuilt(points), Collections.emptyList());
        });
    }

    /**
     * Before a pixie village's pieces are built: returns true when it must not generate.
     *
     * @param pieces the village start's box
     * @param clip   the box its pieces are built in
     */
    public static boolean cancelPixieVillage(World world, StructureBoundingBox pieces, StructureBoundingBox clip) {
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> "pixie_village at " + pieces.minX + " " + pieces.minZ,
                () -> new AdapterHook.Request(IceAndFireEnvelope.key("pixie_village", pieces.minX, pieces.minY, pieces.minZ),
                        IceAndFireEnvelope.pixieVillage(new int[] {pieces.minX, pieces.minZ, pieces.maxX, pieces.maxZ},
                                new int[] {clip.minX, clip.minZ, clip.maxX, clip.maxZ}), Collections.emptyList()));
    }

    /** After a graveyard's site checks, before its template is placed: returns true when it must not generate. */
    public static boolean cancelGraveyard(World world, BlockPos corner, BlockPos opposite) {
        return AdapterHook.cancel(world, IceAndFireAdapter.ID, () -> "graveyard at " + text(corner),
                () -> new AdapterHook.Request(key("graveyard", corner),
                        IceAndFireEnvelope.graveyard(corner.getX(), corner.getZ(), opposite.getX(), opposite.getZ()), Collections.emptyList()));
    }

    /** The kind a generator's class names: fire, ice or lightning, from {@code WorldGen<Kind>Dragon<suffix>}. */
    static String kind(Object generator, String suffix) {
        String name = generator.getClass().getSimpleName();
        String kind = name.replace("WorldGen", "").replace("Dragon" + suffix, "");
        return kind.toLowerCase(java.util.Locale.ROOT);
    }

    private static String key(String family, BlockPos pos) {
        return IceAndFireEnvelope.key(family, pos.getX(), pos.getY(), pos.getZ());
    }

    private static String text(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
