package com.transportoffice;

import net.minecraft.block.Block;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

public class CrateItem extends BlockItem {
    public final boolean heavy;

    public CrateItem(Block block, Settings settings, boolean heavy) {
        super(block, settings);
        this.heavy = heavy;
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        NbtCompound d = Cargo.data(stack);
        if (heavy) tooltip.add(Text.literal("Тяжёлый: несите в руках, присядьте и ткните пустой рукой").formatted(Formatting.RED));
        if (d.contains("deadline")) {
            tooltip.add(Text.literal("Груз: ").formatted(Formatting.GRAY)
                    .append(Text.translatable("filling.transport_office." + d.getString("filling")).formatted(Formatting.GOLD)));
            tooltip.add(Text.literal("Клеймо: " + Cargo.STAMPS[Math.floorMod(d.getInt("stamp"), Cargo.STAMPS.length)]).formatted(Formatting.GRAY));
            tooltip.add(Text.literal("Сдать до: день " + (d.getLong("deadline") / 24000L)).formatted(Formatting.YELLOW));
            tooltip.add(Text.literal("Не ближе " + d.getInt("minDist") + " блоков от точки " + d.getInt("ox") + ", " + d.getInt("oz")).formatted(Formatting.DARK_GRAY));
        } else {
            ContainerComponent cc = stack.get(DataComponentTypes.CONTAINER);
            long used = cc == null ? 0 : cc.stream().filter(s -> !s.isEmpty()).count();
            tooltip.add(Text.literal(used == 0 ? "Пустой ящик" : "Занято слотов: " + used).formatted(Formatting.GRAY));
        }
    }
}
