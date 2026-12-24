package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.List;

import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRailPowered;
import net.minecraft.block.BlockRedstoneWire;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * The blocks of a template that are powered in it and go off at once when they are placed before their
 * power: redstone wire, powered and activator rails, and lit lamps. Nothing tells them when their power
 * comes a moment later. So they are looked at again when everything that is placed now stands: those in
 * the columns of an area that was just written, and those of parts built before that the area can power.
 */
final class Powered {

    /** How far away the block can be that powers another one: a source behind the block beside it. */
    private static final int REACH = 2;

    private final BlockWriter writer;
    private final List<BlockPos> carriers = new ArrayList<>();
    private final List<IBlockState> carrierStates = new ArrayList<>();
    private final List<BlockPos> lamps = new ArrayList<>();
    /** Whether a wire or such a rail is there, also one that the template has without power. */
    private boolean passesOn;

    private Powered(BlockWriter writer) {
        this.writer = writer;
    }

    static Powered of(BlockWriter writer, Placement p, Template template, Box area) {
        Powered powered = new Powered(writer);
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        Box near = Box.between(area.minX() - REACH, area.minY(), area.minZ() - REACH, area.maxX() + REACH, area.maxY(), area.maxZ() + REACH);
        for (TemplateBlock block : template.blocks().in(transform.toTemplate(near))) {
            IBlockState state = block.state();
            boolean lamp = state.getBlock() == Blocks.LIT_REDSTONE_LAMP;
            powered.passesOn |= state.getBlock() == Blocks.REDSTONE_WIRE || state.getBlock() instanceof BlockRailPowered;
            if (lamp || power(state) > 0) {
                BlockPos pos = new BlockPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
                if (lamp) {
                    powered.lamps.add(pos);
                } else {
                    powered.carriers.add(pos);
                    powered.carrierStates.add(state);
                }
            }
        }
        return powered;
    }

    /** Whether a change can be passed on to blocks far away. */
    boolean passesOn() {
        return passesOn;
    }

    /** The power a wire or rail has: a rail has 1 or none; 0 for any other block. */
    private static int power(IBlockState state) {
        Block block = state.getBlock();
        return block == Blocks.REDSTONE_WIRE ? state.getValue(BlockRedstoneWire.POWER)
                : block instanceof BlockRailPowered && state.getValue(BlockRailPowered.POWERED) ? 1 : 0;
    }

    /**
     * Tells the wires and rails that have less power than in the template to look at their power again, as
     * the game tells them. They pass it on, and tell the blocks around them.
     *
     * @return whether one was told, so blocks around it can have changed
     */
    boolean tellCarriers() {
        World world = writer.world;
        boolean told = false;
        for (int i = 0; i < carriers.size(); i++) {
            BlockPos pos = carriers.get(i);
            IBlockState now = world.getBlockState(pos);
            if (now.getBlock() != carrierStates.get(i).getBlock() || power(now) >= power(carrierStates.get(i))) {
                continue;
            }
            told = true;
            // A torch without its wall can take itself away now; it is put back, so it leaves no item.
            BlockWriter.withoutItems(world, true, () -> {
                if (now.getBlock() == Blocks.REDSTONE_WIRE) {
                    now.getBlock().onBlockAdded(world, pos, now);
                } else {
                    now.neighborChanged(world, pos, now.getBlock(), pos);
                }
            });
        }
        return told;
    }

    /** Gives each lamp the state that its power gives. */
    void settleLamps() {
        for (BlockPos pos : lamps) {
            Block now = writer.world.getBlockState(pos).getBlock();
            if (now == Blocks.REDSTONE_LAMP || now == Blocks.LIT_REDSTONE_LAMP) {
                writer.set(pos, (writer.world.isBlockPowered(pos) ? Blocks.LIT_REDSTONE_LAMP : Blocks.REDSTONE_LAMP).getDefaultState());
            }
        }
    }
}
