package com.transportoffice;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;

public class BoardBlockEntity extends BlockEntity {
    private int period = -1;
    private int takenMask = 0;

    public BoardBlockEntity(BlockPos pos, BlockState state) {
        super(TransportOffice.BOARD_BE, pos, state);
    }

    public boolean isTaken(int period, int idx) {
        return this.period == period && (takenMask & (1 << idx)) != 0;
    }

    public void markTaken(int period, int idx) {
        if (this.period != period) {
            this.period = period;
            this.takenMask = 0;
        }
        takenMask |= (1 << idx);
        markDirty();
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.writeNbt(nbt, registries);
        nbt.putInt("period", period);
        nbt.putInt("taken", takenMask);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.readNbt(nbt, registries);
        period = nbt.contains("period") ? nbt.getInt("period") : -1;
        takenMask = nbt.getInt("taken");
    }
}
