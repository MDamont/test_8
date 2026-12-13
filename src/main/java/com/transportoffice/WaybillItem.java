package com.transportoffice;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.List;

public class WaybillItem extends Item {
    public WaybillItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        NbtCompound d = Cargo.data(stack);
        if (!d.contains("kind")) return;
        tooltip.add(Text.literal("Доставить: " + d.getInt("count") + " × ").formatted(Formatting.GOLD)
                .append(Registries.ITEM.get(Identifier.of(d.getString("target"))).getName()));
        tooltip.add(Text.literal("Награда: " + d.getInt("rcount") + " × ").formatted(Formatting.GREEN)
                .append(Registries.ITEM.get(Identifier.of(d.getString("rid"))).getName()));
        tooltip.add(Text.literal("Груз можно везти и в ящиках, сдавать — из инвентаря").formatted(Formatting.GRAY));
        tooltip.add(Text.literal("Не ближе " + d.getInt("minDist") + " блоков от точки отправки").formatted(Formatting.YELLOW));
        tooltip.add(Text.literal("Сдать до: день " + (d.getLong("deadline") / 24000L)).formatted(Formatting.YELLOW));
        tooltip.add(Text.literal("Отправлено с точки " + d.getInt("ox") + ", " + d.getInt("oz")).formatted(Formatting.DARK_GRAY));
    }
}
