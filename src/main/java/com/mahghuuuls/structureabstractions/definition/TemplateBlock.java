package com.mahghuuuls.structureabstractions.definition;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Rotation;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;

/** One block of a template, in template positions. Immutable apart from the shared NBT copy rule. */
public final class TemplateBlock {

    private final int x;
    private final int y;
    private final int z;
    private final IBlockState state;
    private final NBTTagCompound tileData;
    private final boolean air;
    private final Rotation dataTurn;

    /**
     * @param air whether the block is air; captured air is kept in the template file but never
     *            written, since the world's own blocks are preserved there unless a clear space says otherwise
     */
    public TemplateBlock(int x, int y, int z, IBlockState state, @Nullable NBTTagCompound tileData, boolean air) {
        this(x, y, z, state, tileData, air, Rotation.NONE);
    }

    /** @param dataTurn see {@link #dataTurn()} */
    TemplateBlock(int x, int y, int z, IBlockState state, @Nullable NBTTagCompound tileData, boolean air, Rotation dataTurn) {
        this.dataTurn = dataTurn;
        this.x = x;
        this.y = y;
        this.z = z;
        this.state = state;
        this.tileData = tileData;
        this.air = air;
    }

    public boolean air() {
        return air;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public IBlockState state() {
        return state;
    }

    /** Whether it has tile entity data, without making a copy. */
    boolean hasData() {
        return tileData != null;
    }

    /** A fresh copy of the block's tile entity data, or null when it has none. */
    @Nullable
    public NBTTagCompound tileData() {
        return tileData == null ? null : tileData.copy();
    }

    /**
     * How far the block was turned already without its data. The game turns the data of a block only
     * when the block stands in a world, so whoever puts it there turns the data by this too.
     */
    public Rotation dataTurn() {
        return dataTurn;
    }
}
