package com.mahghuuuls.structureabstractions.definition;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBanner;
import net.minecraft.block.BlockBasePressurePlate;
import net.minecraft.block.BlockBush;
import net.minecraft.block.BlockButton;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockCake;
import net.minecraft.block.BlockCarpet;
import net.minecraft.block.BlockCocoa;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockDragonEgg;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockFlowerPot;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockLever;
import net.minecraft.block.BlockRailBase;
import net.minecraft.block.BlockRedstoneDiode;
import net.minecraft.block.BlockRedstoneWire;
import net.minecraft.block.BlockReed;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockStandingSign;
import net.minecraft.block.BlockTorch;
import net.minecraft.block.BlockTripWireHook;
import net.minecraft.block.BlockVine;
import net.minecraft.block.BlockWallSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;

/** Checks the doors a template's author marked, so that each can be opened without breaking anything. */
final class DoorRules {

    private DoorRules() {
    }

    /**
     * Adds what makes the template unusable to {@code problems}, and what an author should know
     * to {@code notes}.
     */
    static void check(String sidecar, Declarations d, TemplateBlocks blocks, Box template, List<String> problems, List<String> notes) {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < d.doors().size(); i++) {
            Door door = d.doors().get(i);
            String what = sidecar + " door " + door.name() + " at " + door.cells() + " ";
            if (!names.add(door.name())) {
                problems.add(sidecar + " declares door " + door.name() + " more than once");
            }
            for (Door other : d.doors().subList(0, i)) {
                if (other.cells().intersects(door.cells())) {
                    problems.add(what + "meets door " + other.name());
                }
            }
            String place = door.placeProblem(template);
            if (place != null) {
                problems.add(what + place);
                continue;
            }
            content(what, door.cells(), d, blocks, problems);
            behind(what, door, d, blocks, template, notes);
        }
    }

    /** Opening a door takes its blocks away and clears its cells, so nothing in it or on it may be lost by that. */
    private static void content(String what, Box cells, Declarations d, TemplateBlocks blocks, List<String> problems) {
        for (Marker m : d.markers()) {
            if (cells.contains(m.x(), m.y(), m.z())) {
                problems.add(what + "holds marker " + m.name());
            }
        }
        for (Box kept : d.preserve().boxes()) {
            if (kept.intersects(cells)) {
                problems.add(what + "meets a preserve space; a place cannot be both opened and kept");
                break;
            }
        }
        Box around = Box.between(cells.minX() - 1, cells.minY(), cells.minZ() - 1, cells.maxX() + 1, cells.maxY(), cells.maxZ() + 1);
        for (TemplateBlock b : blocks.in(around)) {
            if (b.air()) {
                continue;
            }
            String block = b.state().getBlock().getRegistryName() + " at " + b.x() + "," + b.y() + "," + b.z();
            if (cells.contains(b.x(), b.y(), b.z())) {
                if (b.tileData() != null) {
                    problems.add(what + "holds " + block + ", a block with saved data");
                }
                continue;
            }
            for (EnumFacing side : EnumFacing.VALUES) {
                if (cells.contains(b.x() + side.getXOffset(), b.y() + side.getYOffset(), b.z() + side.getZOffset()) && holdsOnTo(b.state(), side)) {
                    problems.add(what + "carries " + block + ", which would drop when the door is opened");
                }
            }
        }
    }

    /** One note when a cell inside the template next to the door is not cleared, so an opened door may lead into rock or a wall. */
    private static void behind(String what, Door door, Declarations d, TemplateBlocks blocks, Box template, List<String> notes) {
        EnumFacing out = EnumFacing.byHorizontalIndex(door.side(template));
        Box cells = door.cells().offset(-out.getXOffset(), 0, -out.getZOffset());
        int closed = 0;
        String first = null;
        for (int y = cells.minY(); y <= cells.maxY(); y++) {
            for (int x = cells.minX(); x <= cells.maxX(); x++) {
                for (int z = cells.minZ(); z <= cells.maxZ(); z++) {
                    if (!d.clear().contains(x, y, z)) {
                        closed++;
                        first = first == null ? x + "," + y + "," + z : first;
                    }
                }
            }
        }
        for (TemplateBlock b : blocks.in(cells)) {
            // A clear space does not remove a block of the template itself.
            if (!b.air() && cells.contains(b.x(), b.y(), b.z()) && d.clear().contains(b.x(), b.y(), b.z()) && b.state().getMaterial().blocksMovement()) {
                closed++;
                first = first == null ? b.x() + "," + b.y() + "," + b.z() : first;
            }
        }
        if (closed > 0) {
            notes.add(what + "has " + closed + " cell(s) behind it that are solid or in no clear space, the first at " + first
                    + "; an opened door would lead into rock or a wall there, so declare a clear space behind it");
        }
    }

    /**
     * Whether a block drops, falls or breaks when the block on that side of it goes away. Blocks of
     * other mods are known by the game's class they extend; there is no way to ask one.
     */
    private static boolean holdsOnTo(IBlockState state, EnumFacing side) {
        Block block = state.getBlock();
        if (block instanceof BlockTorch) {
            return state.getValue(BlockTorch.FACING).getOpposite() == side;
        }
        if (block instanceof BlockLadder) {
            return state.getValue(BlockLadder.FACING).getOpposite() == side;
        }
        if (block instanceof BlockWallSign) {
            return state.getValue(BlockWallSign.FACING).getOpposite() == side;
        }
        if (block instanceof BlockBanner.BlockBannerHanging) {
            return state.getValue(BlockBanner.FACING).getOpposite() == side;
        }
        if (block instanceof BlockTripWireHook) {
            return state.getValue(BlockTripWireHook.FACING).getOpposite() == side;
        }
        if (block instanceof BlockButton) {
            return state.getValue(BlockButton.FACING).getOpposite() == side;
        }
        if (block instanceof BlockLever) {
            return state.getValue(BlockLever.FACING).getFacing().getOpposite() == side;
        }
        if (block instanceof BlockCocoa) {
            return state.getValue(BlockCocoa.FACING) == side;
        }
        if (block instanceof BlockVine) {
            return side.getAxis().isHorizontal() && state.getValue(BlockVine.getPropertyFor(side));
        }
        return side == EnumFacing.DOWN && (block instanceof BlockFalling || block instanceof BlockDragonEgg || block instanceof BlockBush || block instanceof BlockCarpet
                || block instanceof BlockSnow || block instanceof BlockRailBase || block instanceof BlockRedstoneWire
                || block instanceof BlockRedstoneDiode || block instanceof BlockBasePressurePlate || block instanceof BlockDoor
                || block instanceof BlockStandingSign || block instanceof BlockBanner || block instanceof BlockFlowerPot
                || block instanceof BlockCake || block instanceof BlockReed || block instanceof BlockCactus);
    }
}
