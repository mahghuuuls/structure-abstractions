package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EntitySpawnPlacementRegistry;
import net.minecraft.util.EntitySelectors;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;

/**
 * Finds a spot around one creature place where a creature can stand, together with what it rides
 * and what rides it. The one owner of what a good spot is. Looks only at loaded land, because the
 * game would load the rest, or take it for free space.
 */
final class RoomFinder {

    /** A little below the top of the place's block, so that a carpet or a slab on the place is not a wall. */
    private static final double EYE = 0.99;

    /**
     * How far beyond a box the game looks for its collision check: at the next block, from a fence,
     * pane or wall there at its neighbours, and from stairs among these at theirs.
     */
    private static final int LOOKED_AT = 3;

    private final World world;
    private final SavedPlace place;
    private final VolumeSet space;
    private final List<BlockPos> steps;
    private int looked;

    /**
     * @param space  the structure space; nothing arrives outside it
     * @param spread how many blocks from the place a spot can be, in each direction
     */
    RoomFinder(World world, SavedPlace place, VolumeSet space, int spread) {
        this.world = world;
        this.place = place;
        this.space = space;
        this.steps = steps(spread, place.x & 15, place.z & 15);
    }

    /**
     * Puts an arrival on the best free spot: near before far, and with a floor before without one.
     * For a creature that lives in water, spots in water come first instead.
     *
     * @return the spot, or null when there is none; the arrival is then somewhere around the place
     */
    @Nullable
    BlockPos settle(Arrival arrival) {
        boolean swims = livesInWater(arrival.creature());
        BlockPos second = null;
        for (BlockPos step : steps) {
            looked++;
            BlockPos spot = step.add(place.x, place.y, place.z);
            if (!space.contains(spot.getX(), spot.getY(), spot.getZ()) || LoadedChunks.get(world, spot.getX() >> 4, spot.getZ() >> 4) == null) {
                continue;
            }
            arrival.moveTo(spot);
            if (isGood(arrival)) {
                if (swims ? world.getBlockState(spot).getMaterial() == Material.WATER : world.collidesWithAnyBlock(arrival.lowest().getEntityBoundingBox().offset(0, -1, 0))) {
                    return spot;
                }
                second = second == null ? spot : second;
            }
        }
        if (second != null) {
            arrival.moveTo(second);
        }
        return second;
    }

    /** How many spots this finder has looked at. */
    int looked() {
        return looked;
    }

    /** Whether an arrival has room where it is now. */
    boolean isGood(Arrival arrival) {
        boolean swims = livesInWater(arrival.creature());
        double feet = arrival.lowest().getEntityBoundingBox().minY;
        for (Entity body : arrival.bodies()) {
            AxisAlignedBB box = body.getEntityBoundingBox();
            // Some riders, such as a skeleton on a spider, sit so low that they reach into the floor.
            box = new AxisAlignedBB(box.minX, Math.max(box.minY, feet), box.minZ, box.maxX, box.maxY, box.maxZ);
            if (!isLoaded(box) || world.collidesWithAnyBlock(box) || (swims ? world.isMaterialInBB(box, Material.LAVA) : world.containsAnyLiquid(box))) {
                return false;
            }
            if (!world.getEntitiesInAABBexcluding(body, box, e -> isInTheWay(e) && !arrival.has(e)).isEmpty()) {
                return false;
            }
        }
        AxisAlignedBB lowest = arrival.lowest().getEntityBoundingBox();
        // Only what has a box stops the line: grass does not, a closed door does.
        Vec3d middle = new Vec3d((lowest.minX + lowest.maxX) / 2, (lowest.minY + lowest.maxY) / 2, (lowest.minZ + lowest.maxZ) / 2);
        return world.rayTraceBlocks(new Vec3d(place.x + 0.5, place.y + EYE, place.z + 0.5), middle, false, true, false) == null;
    }

    private static boolean isInTheWay(Entity entity) {
        // A dragon's corpse can lie there for good.
        return !entity.isDead && entity.preventEntitySpawning && EntitySelectors.NOT_SPECTATING.apply(entity) && !(entity instanceof EntityLivingBase && ((EntityLivingBase) entity).getHealth() <= 0);
    }

    /** Whether all land that a check of this box and of the way to it looks at is loaded. */
    private boolean isLoaded(AxisAlignedBB box) {
        int minX = Math.min(place.x, MathHelper.floor(box.minX)) - LOOKED_AT >> 4;
        int maxX = Math.max(place.x, MathHelper.floor(box.maxX)) + LOOKED_AT >> 4;
        int minZ = Math.min(place.z, MathHelper.floor(box.minZ)) - LOOKED_AT >> 4;
        int maxZ = Math.max(place.z, MathHelper.floor(box.maxZ)) + LOOKED_AT >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (LoadedChunks.get(world, x, z) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean livesInWater(EntityLiving creature) {
        if (creature.canBreatheUnderwater()) {
            return true;
        }
        for (Class<?> c = creature.getClass(); c != EntityLiving.class; c = c.getSuperclass()) {
            if (EntitySpawnPlacementRegistry.getPlacementForEntity(c.asSubclass(Entity.class)) == EntityLiving.SpawnPlacementType.IN_WATER) {
                return true;
            }
        }
        return false;
    }

    /**
     * The spots to look at, as steps from the place: ring after ring, in each at its height first,
     * then one higher, then one lower. Of equal ones those in the place's own chunk come first: a
     * creature there is saved together with its place, so a crash cannot part them.
     *
     * @param inX where the place is in its chunk, 0 to 15
     */
    static List<BlockPos> steps(int spread, int inX, int inZ) {
        List<BlockPos> all = new ArrayList<>();
        for (int y = -1; y <= 1; y++) {
            for (int x = -spread; x <= spread; x++) {
                for (int z = -spread; z <= spread; z++) {
                    all.add(new BlockPos(x, y, z));
                }
            }
        }
        List<Integer> heights = Arrays.asList(0, 1, -1);
        all.sort(Comparator.<BlockPos>comparingInt(s -> Math.max(Math.abs(s.getX()), Math.abs(s.getZ())))
                .thenComparingInt(s -> heights.indexOf(s.getY()))
                .thenComparing(s -> inX + s.getX() >> 4 != 0 || inZ + s.getZ() >> 4 != 0));
        return Collections.unmodifiableList(all);
    }
}
