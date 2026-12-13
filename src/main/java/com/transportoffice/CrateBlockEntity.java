package com.transportoffice;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Поставленный ящик: хранит содержимое (9 слотов лёгкий, 27 тяжёлый) и данные контракта. */
public class CrateBlockEntity extends BlockEntity implements Inventory, NamedScreenHandlerFactory {
    private final boolean heavy;
    private DefaultedList<ItemStack> items;
    private NbtCompound custom = new NbtCompound();

    public CrateBlockEntity(BlockPos pos, BlockState state) {
        super(TransportOffice.CRATE_BE, pos, state);
        this.heavy = state.getBlock() instanceof CrateBlock cb && cb.heavy;
        this.items = DefaultedList.ofSize(heavy ? 27 : 9, ItemStack.EMPTY);
    }

    public boolean isSealed() {
        return custom.contains("deadline");
    }

    /** Загрузить данные из предмета при установке. */
    public void fromStack(ItemStack stack) {
        custom = Cargo.data(stack);
        ContainerComponent cc = stack.get(DataComponentTypes.CONTAINER);
        if (cc != null) {
            List<ItemStack> l = cc.stream().toList();
            for (int i = 0; i < l.size() && i < items.size(); i++) items.set(i, l.get(i).copy());
        }
        markDirty();
    }

    /** Собрать предмет (с содержимым) при подъёме/разрушении. */
    public ItemStack toStack() {
        ItemStack s = new ItemStack(heavy ? TransportOffice.HEAVY_CRATE : TransportOffice.CRATE);
        if (!custom.isEmpty()) {
            s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom.copy()));
            if (custom.contains("filling")) {
                s.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(Cargo.indexOf(custom.getString("filling")) + 1));
            }
        }
        boolean any = false;
        for (ItemStack t : items) if (!t.isEmpty()) { any = true; break; }
        if (any) {
            List<ItemStack> copy = new ArrayList<>();
            for (ItemStack t : items) copy.add(t.copy());
            s.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(copy));
        }
        return s;
    }

    // ---- Inventory ----
    @Override public int size() { return items.size(); }
    @Override public boolean isEmpty() { for (ItemStack s : items) if (!s.isEmpty()) return false; return true; }
    @Override public ItemStack getStack(int slot) { return items.get(slot); }
    @Override public ItemStack removeStack(int slot, int amount) {
        ItemStack r = Inventories.splitStack(items, slot, amount);
        if (!r.isEmpty()) markDirty();
        return r;
    }
    @Override public ItemStack removeStack(int slot) { return Inventories.removeStack(items, slot); }
    @Override public void setStack(int slot, ItemStack stack) { items.set(slot, stack); markDirty(); }
    @Override public boolean canPlayerUse(PlayerEntity player) { return Inventory.canPlayerUse(this, player); }
    @Override public void clear() { items.clear(); }
    @Override public boolean isValid(int slot, ItemStack stack) {
        return !isSealed() && !(stack.getItem() instanceof CrateItem);
    }

    // ---- GUI ----
    @Override public Text getDisplayName() { return Text.literal(heavy ? "Тяжёлый ящик" : "Ящик"); }
    @Override
    public ScreenHandler createMenu(int syncId, PlayerInventory inv, PlayerEntity player) {
        return new GenericContainerScreenHandler(heavy ? ScreenHandlerType.GENERIC_9X3 : ScreenHandlerType.GENERIC_9X1,
                syncId, inv, this, heavy ? 3 : 1);
    }

    // ---- NBT ----
    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.writeNbt(nbt, registries);
        Inventories.writeNbt(nbt, items, registries);
        nbt.put("custom", custom.copy());
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.readNbt(nbt, registries);
        items = DefaultedList.ofSize(heavy ? 27 : 9, ItemStack.EMPTY);
        Inventories.readNbt(nbt, items, registries);
        custom = nbt.getCompound("custom");
    }
}
