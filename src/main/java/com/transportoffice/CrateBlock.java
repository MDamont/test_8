package com.transportoffice;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class CrateBlock extends BlockWithEntity {
    public static final MapCodec<CrateBlock> CODEC = createCodec(s -> new CrateBlock(s, false));
    public final boolean heavy;

    public CrateBlock(Settings settings, boolean heavy) {
        super(settings);
        this.heavy = heavy;
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new CrateBlockEntity(pos, state);
    }

    @Override
    protected BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.onPlaced(world, pos, state, placer, stack);
        if (!world.isClient && world.getBlockEntity(pos) instanceof CrateBlockEntity be) {
            be.fromStack(stack);
        }
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !player.isCreative() && world.getBlockEntity(pos) instanceof CrateBlockEntity be) {
            Block.dropStack(world, pos, be.toStack());
        }
        return super.onBreak(world, pos, state, player);
    }

    /** Без шифта — взять ящик в руки. С шифтом и свободными руками — открыть окно загрузки/выгрузки. */
    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (world.isClient) return ActionResult.SUCCESS;
        if (!(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
        if (!player.isSneaking()) {
            Carry.takeBlock(sp, world, pos);
            return ActionResult.CONSUME;
        }
        if (Carry.isCarrying(player)) return ActionResult.PASS;
        if (world.getBlockEntity(pos) instanceof CrateBlockEntity be) {
            if (be.isSealed()) {
                player.sendMessage(Text.literal("Ящик опечатан конторой. Его нужно просто довезти.").formatted(Formatting.GRAY), true);
            } else {
                player.openHandledScreen(be);
            }
        }
        return ActionResult.CONSUME;
    }
}
