package com.mahghuuuls.structureabstractions.integration.dungeons2;

import java.util.Collections;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHook;
import com.someguyssoftware.dungeons2.model.Dungeon;
import com.someguyssoftware.dungeons2.model.Room;
import com.someguyssoftware.gottschcore.positional.ICoords;

import net.minecraft.world.World;

/** What the Dungeons2 Mixin calls. The Mixin only forwards; the translation to the gate is here. */
public final class DungeonsHooks {

    private DungeonsHooks() {
    }

    /** True while the adapter is on; every hook entry point asks this before it reads anything of the mod. */
    public static boolean active() {
        return AdapterHook.active(DungeonsAdapter.ID);
    }

    /**
     * Called when Dungeons2 has planned a dungeon at a site, before its first block write.
     * Returns true when the plan must be dropped. A plan without room bounds is an error, which
     * turns the adapter off and lets Dungeons2 continue unchanged.
     */
    public static boolean cancelPlan(World world, ICoords site, Dungeon dungeon) {
        return AdapterHook.cancel(world, DungeonsAdapter.ID,
                () -> "dungeon planned at site " + site.getX() + " " + site.getY() + " " + site.getZ(),
                () -> {
                    Room e = dungeon.getEntrance();
                    Box entrance = Box.between(e.getMinX(), e.getMinY(), e.getMinZ(), e.getMaxX(), e.getMaxY(), e.getMaxZ());
                    if (dungeon.getMinX() == null || dungeon.getMinY() == null || dungeon.getMinZ() == null
                            || dungeon.getMaxX() == null || dungeon.getMaxY() == null || dungeon.getMaxZ() == null) {
                        throw new IllegalStateException("the planned dungeon has no room bounds");
                    }
                    Box rooms = Box.between(dungeon.getMinX(), dungeon.getMinY(), dungeon.getMinZ(),
                            dungeon.getMaxX(), dungeon.getMaxY(), dungeon.getMaxZ());
                    String key = DungeonsEnvelope.key(site.getX(), site.getY(), site.getZ(), entrance);
                    return new AdapterHook.Request(key, DungeonsEnvelope.of(rooms, entrance),
                            Collections.singletonList(DungeonsEnvelope.approach(entrance)));
                });
    }
}
