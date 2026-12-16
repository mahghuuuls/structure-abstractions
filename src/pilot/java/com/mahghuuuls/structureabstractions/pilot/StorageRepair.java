package com.mahghuuuls.structureabstractions.pilot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;

/**
 * What a mod does when its house has blocks of Simple Storage Network and Colossal Chests. The
 * library writes the saved data of a block as captured, so positions and directions inside it are
 * still those of the place where the house was captured. This puts them right, from what stands in
 * the world now, for a house with one network master and one colossal chest.
 * It uses the saved data only, so the pilot needs neither mod to load.
 */
final class StorageRepair {

    private static final String NETWORK = "storagenetwork";
    private static final String CHESTS = "colossalchests";

    private StorageRepair() {
    }

    /** Puts the positions and directions between the two corners right; returns how many blocks it changed. */
    static int repair(World world, BlockPos from, BlockPos to, Rotation turned) {
        List<TileEntity> tiles = tiles(world, from, to);
        BlockPos master = first(tiles, NETWORK, "master");
        BlockPos core = first(tiles, CHESTS, "colossal_chest");
        int changed = 0;
        for (TileEntity tile : tiles) {
            NBTTagCompound data = tile.writeToNBT(new NBTTagCompound());
            NBTTagCompound before = data.copy();
            if (master != null && data.hasKey("connectable") && isOf(tile, NETWORK)) {
                move(data.getCompoundTag("connectable").getCompoundTag("self"), world, tile.getPos());
                move(data.getCompoundTag("connectable").getCompoundTag("master"), world, master);
                if (data.hasKey("direction")) {
                    data.setInteger("direction", turned.rotate(EnumFacing.byIndex(data.getInteger("direction"))).getIndex());
                }
                if (data.getCompoundTag("itemStorage").hasKey("inventoryFace")) {
                    EnumFacing face = EnumFacing.byName(data.getCompoundTag("itemStorage").getString("inventoryFace"));
                    data.getCompoundTag("itemStorage").setString("inventoryFace", turned.rotate(face).getName());
                }
            }
            if (core != null && isOf(tile, CHESTS) && data.hasKey("corePosition")) {
                data.setIntArray("corePosition", ints(core));
            }
            if (is(tile, CHESTS, "colossal_chest")) {
                // Not for the items: the client draws the chest and the marks on its interfaces from these.
                data.setInteger("rotation", turned.rotate(EnumFacing.byIndex(data.getInteger("rotation"))).getIndex());
                turn(data.getCompoundTag("renderOffset"), turned);
                data.getCompoundTag("interfaceLocations").setTag("collection", openings(tiles));
            }
            if (!data.equals(before)) {
                // A new one reads the data into an object that has not looked at the old positions yet.
                world.setTileEntity(tile.getPos(), TileEntity.create(world, data));
                world.notifyBlockUpdate(tile.getPos(), world.getBlockState(tile.getPos()), world.getBlockState(tile.getPos()), 3);
                changed++;
            }
        }
        return changed;
    }

    /** What the network's master finds through its cables, what the chest holds, and where each block says it is. */
    static String report(World world, BlockPos from, BlockPos to) {
        StringBuilder text = new StringBuilder();
        for (TileEntity tile : tiles(world, from, to)) {
            NBTTagCompound data = tile.writeToNBT(new NBTTagCompound());
            if (isOf(tile, NETWORK) && data.hasKey("connectable")) {
                NBTTagCompound self = data.getCompoundTag("connectable").getCompoundTag("self");
                text.append("cable at ").append(xyz(tile.getPos())).append(" says ").append(self.getInteger("X")).append(' ').append(self.getInteger("Y"))
                        .append(' ').append(self.getInteger("Z")).append(data.hasKey("direction") ? " towards "
                        + EnumFacing.byIndex(data.getInteger("direction")).getName() : "").append("; ");
            } else if (isOf(tile, CHESTS) && data.hasKey("corePosition")) {
                int[] core = data.getIntArray("corePosition");
                text.append("chest interface at ").append(xyz(tile.getPos())).append(" says its core is at ").append(core[0]).append(' ').append(core[1])
                        .append(' ').append(core[2]).append("; ");
            } else if (is(tile, NETWORK, "master")) {
                text.append("network at ").append(xyz(tile.getPos())).append(" finds ").append(found(tile)).append("; ");
            } else if (is(tile, CHESTS, "colossal_chest")) {
                List<ItemStack> held = new ArrayList<>();
                for (int i = 0; i < ((IInventory) tile).getSizeInventory(); i++) {
                    held.add(((IInventory) tile).getStackInSlot(i));
                }
                text.append("chest at ").append(xyz(tile.getPos())).append(" with ").append(held.size()).append(" slots holds ").append(count(held)).append("; ");
            }
        }
        return text.length() == 0 ? "no storage blocks" : text.toString();
    }

    private static String found(TileEntity master) {
        try {
            List<ItemStack> stacks = new ArrayList<>();
            for (Object stack : (Collection<?>) master.getClass().getMethod("getStacks").invoke(master)) {
                stacks.add((ItemStack) stack);
            }
            return count(stacks);
        } catch (ReflectiveOperationException e) {
            return "an error: " + e + " " + e.getCause();
        }
    }

    private static String count(List<ItemStack> stacks) {
        Map<String, Integer> items = new TreeMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                items.merge(String.valueOf(stack.getItem().getRegistryName()), stack.getCount(), Integer::sum);
            }
        }
        return items.toString();
    }

    /** Where a network can reach the chest: its core and its interfaces, in the form the chest saves them. */
    private static NBTTagList openings(List<TileEntity> tiles) {
        NBTTagList all = new NBTTagList();
        for (TileEntity tile : tiles) {
            if (is(tile, CHESTS, "colossal_chest") || is(tile, CHESTS, "interface")) {
                NBTTagCompound element = new NBTTagCompound();
                element.setTag("element", new NBTTagIntArray(ints(tile.getPos())));
                all.appendTag(element);
            }
        }
        return all;
    }

    /** Turns a direction with fractions around the vertical axis. */
    private static void turn(NBTTagCompound vector, Rotation turned) {
        Vec3i east = turned.rotate(EnumFacing.EAST).getDirectionVec();
        Vec3i south = turned.rotate(EnumFacing.SOUTH).getDirectionVec();
        double x = vector.getDouble("x");
        double z = vector.getDouble("z");
        vector.setDouble("x", x * east.getX() + z * south.getX());
        vector.setDouble("z", x * east.getZ() + z * south.getZ());
    }

    private static int[] ints(BlockPos pos) {
        return new int[] {pos.getX(), pos.getY(), pos.getZ()};
    }

    private static void move(NBTTagCompound position, World world, BlockPos to) {
        position.setInteger("Dim", world.provider.getDimension());
        position.setInteger("X", to.getX());
        position.setInteger("Y", to.getY());
        position.setInteger("Z", to.getZ());
    }

    private static BlockPos first(List<TileEntity> tiles, String mod, String block) {
        for (TileEntity tile : tiles) {
            if (is(tile, mod, block)) {
                return tile.getPos();
            }
        }
        return null;
    }

    private static boolean is(TileEntity tile, String mod, String block) {
        return new ResourceLocation(mod, block).equals(tile.getBlockType().getRegistryName());
    }

    private static boolean isOf(TileEntity tile, String mod) {
        return mod.equals(tile.getBlockType().getRegistryName().getNamespace());
    }

    private static List<TileEntity> tiles(World world, BlockPos from, BlockPos to) {
        List<TileEntity> tiles = new ArrayList<>();
        for (BlockPos pos : BlockPos.getAllInBox(from, to)) {
            TileEntity tile = world.getTileEntity(pos);
            if (tile != null) {
                tiles.add(tile);
            }
        }
        return tiles;
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
