package com.transportoffice;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ящики «в руках»: хранятся вне инвентаря. Либо один тяжёлый, либо до трёх лёгких.
 * (Не сохраняется между перезапусками: при выходе и смерти ящики выпадают.)
 */
public final class Carry {
    public static final int MAX_LIGHT = 3;
    private static final Map<UUID, List<ItemStack>> MAP = new HashMap<>();
    private static final Map<Integer, int[]> VIS = new HashMap<>(); // клиент: id -> {тяжёлый, лёгких}

    // ---------- клиентская сторона (отрисовка и предсказание) ----------
    public static void setVis(int id, int heavy, int light) { VIS.put(id, new int[]{heavy, light}); }
    public static boolean visHeavy(int id) { int[] v = VIS.get(id); return v != null && v[0] > 0; }
    public static int visLight(int id) { int[] v = VIS.get(id); return v == null ? 0 : v[1]; }

    /** Несёт ли игрок что-нибудь (работает на обеих сторонах). */
    public static boolean carrying(PlayerEntity p) {
        if (p.getWorld().isClient) return visHeavy(p.getId()) || visLight(p.getId()) > 0;
        return isCarrying(p);
    }

    // ---------- серверная сторона ----------
    public static List<ItemStack> list(PlayerEntity p) {
        return MAP.computeIfAbsent(p.getUuid(), k -> new ArrayList<>());
    }

    public static boolean isCarrying(PlayerEntity p) {
        List<ItemStack> l = MAP.get(p.getUuid());
        return l != null && !l.isEmpty();
    }

    public static boolean hasHeavy(PlayerEntity p) {
        for (ItemStack s : list(p)) if (TransportOffice.isHeavy(s)) return true;
        return false;
    }

    public static int lightCount(PlayerEntity p) {
        int n = 0;
        for (ItemStack s : list(p)) if (!TransportOffice.isHeavy(s)) n++;
        return n;
    }

    /** null — можно взять; иначе текст причины. */
    public static String canTake(PlayerEntity p, ItemStack s) {
        ItemStack main = p.getMainHandStack(), off = p.getOffHandStack();
        if ((!main.isEmpty() && !(main.getItem() instanceof CrateItem)) || (!off.isEmpty() && !(off.getItem() instanceof CrateItem))) {
            return "Освободите обе руки, чтобы взять ящик.";
        }
        if (TransportOffice.isHeavy(s)) {
            return isCarrying(p) ? "Руки заняты: тяжёлый ящик берут пустыми руками." : null;
        }
        if (hasHeavy(p)) return "Руки заняты тяжёлым ящиком.";
        if (lightCount(p) >= MAX_LIGHT) return "Больше трёх лёгких ящиков не унести.";
        return null;
    }

    public static void add(ServerPlayerEntity p, ItemStack s) {
        list(p).add(s.copyWithCount(1));
        sync(p);
        p.closeHandledScreen(); // любое взятие ящика закрывает окно хранилища
        p.getWorld().playSound(null, p.getBlockPos(), SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.PLAYERS, 0.8F, 0.85F);
        p.sendMessage(Text.literal(hasHeavy(p) ? "Тяжёлый ящик в руках"
                : "Лёгких ящиков в руках: " + lightCount(p) + "/" + MAX_LIGHT).formatted(Formatting.GRAY), true);
    }

    public static void sync(ServerPlayerEntity p) {
        MinecraftServer server = p.getServer();
        if (server == null) return;
        CarryPayload payload = new CarryPayload(p.getId(), hasHeavy(p) ? 1 : 0, lightCount(p));
        for (ServerPlayerEntity r : server.getPlayerManager().getPlayerList()) ServerPlayNetworking.send(r, payload);
    }

    public static void syncTo(ServerPlayerEntity receiver, MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            ServerPlayNetworking.send(receiver, new CarryPayload(p.getId(), hasHeavy(p) ? 1 : 0, lightCount(p)));
        }
    }

    public static void dropAll(ServerPlayerEntity p) {
        List<ItemStack> l = MAP.get(p.getUuid());
        if (l == null || l.isEmpty()) return;
        for (ItemStack s : new ArrayList<>(l)) p.dropItem(s, false);
        l.clear();
        sync(p);
    }

    /** Взять поставленный ящик в руки. */
    public static void takeBlock(ServerPlayerEntity sp, World world, BlockPos pos) {
        BlockEntity be = world.getBlockEntity(pos);
        if (!(be instanceof CrateBlockEntity cbe)) return;
        ItemStack st = cbe.toStack();
        String err = canTake(sp, st);
        if (err != null) {
            sp.sendMessage(Text.literal(err).formatted(Formatting.RED), true);
            return;
        }
        world.removeBlock(pos, false);
        add(sp, st);
    }
}
