package com.transportoffice;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.util.math.Direction;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Cargo {
    // ===== НАСТРОЙКИ (config/transport_office.json) =====
    public static long periodTicks = 120000L;          // обновление заказов и курса: 5 игровых дней
    public static int offersPerBoard = 4;               // 1..8
    public static int[] tiers = {200, 500, 1000, 1500}; // минимальные расстояния сдачи
    public static double pointsScale = 1.0;             // общий множитель очков
    // ====================================================
    public static final long PRICE_PERIOD = 120000L;
    public static final double HEAVY_WEIGHT = 3.0;

    // Ящики, которые выдаёт контора (плата за перевозку, очков за ящик на 500 блоков)
    public static final String[] FILLINGS = {"grain", "coal", "fish", "milk", "apples", "wood", "ore", "ingots", "cloth"};
    public static final double[] FEE = {4, 5, 6, 6, 4, 3, 8, 12, 8};
    public static final String[] STAMPS = {"«Север»", "«Путеец»", "«Бельский и сыновья»", "«Речной торг»", "«Угольная компания»", "«Рассвет»"};

    // Товары своего производства: id, очков за штуку (себестоимость), мин., макс., шаг количества
    public static final String[] GOODS = {
            "minecraft:iron_sword", "minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:iron_shovel",
            "minecraft:iron_hoe", "minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings",
            "minecraft:iron_boots", "minecraft:shield", "minecraft:bow", "minecraft:crossbow",
            "minecraft:wheat", "minecraft:coal", "minecraft:iron_ingot", "minecraft:gold_ingot",
            "minecraft:oak_log", "minecraft:bread", "minecraft:cobblestone"};
    public static final double[] GOOD_VALUE = {8.5, 12, 12, 4.5, 8, 20, 32, 28, 16, 5, 1.5, 6,
            0.1, 0.4, 4.0, 5.5, 0.15, 0.5, 0.03};
    public static final int[] GOOD_MIN = {10, 8, 8, 10, 10, 6, 4, 4, 6, 8, 10, 8,
            256, 128, 64, 32, 256, 128, 512};
    public static final int[] GOOD_MAX = {40, 30, 30, 40, 40, 20, 12, 14, 20, 24, 40, 24,
            1024, 768, 384, 192, 1024, 512, 2048};
    public static final int[] GOOD_STEP = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            16, 16, 16, 16, 16, 16, 16};

    // Награды-ресурсы: диапазон цены в очках (меняется каждые 5 дней). Лазурит считается за 8 штук.
    public static final String[] RES = {"minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:lapis_lazuli", "minecraft:diamond"};
    public static final double[] PMIN = {1, 3, 4, 50};
    public static final double[] PMAX = {7, 8, 10, 70};
    public static final int[] RUNIT = {1, 1, 8, 1};

    public record Offer(int kind, String target, int count, int heavy, int days, int minDist,
                        String rewardId, int rewardCount, double points) {}

    public record CustomDef(int kind, String target, int count, int heavy, int days, int minDist,
                            String rewardId, int rewardCount) {}

    public record Reward(String id, int count) {}

    public static final List<CustomDef> CUSTOM = new ArrayList<>();

    public static int indexOf(String f) {
        for (int i = 0; i < FILLINGS.length; i++) if (FILLINGS[i].equals(f)) return i;
        return 0;
    }

    public static double goodValue(String id) {
        for (int i = 0; i < GOODS.length; i++) if (GOODS[i].equals(id)) return GOOD_VALUE[i];
        return 1.0;
    }

    public static NbtCompound data(ItemStack s) {
        NbtComponent c = s.get(DataComponentTypes.CUSTOM_DATA);
        return c == null ? new NbtCompound() : c.copyNbt();
    }

    public static int period(ServerWorld w) {
        return (int) (w.getTime() / periodTicks);
    }

    private static int tierDist(int tier) {
        return tiers[Math.max(0, Math.min(tier, tiers.length - 1))];
    }

    /** Курс (очков за единицу) на данный 5-дневный период. */
    public static double price(int res, int pricePeriod) {
        Random r = new Random(pricePeriod * 104729L + res * 31L + 1913L);
        double v = PMIN[res] + r.nextDouble() * (PMAX[res] - PMIN[res]);
        return Math.round(v * 10.0) / 10.0;
    }

    /** Случайное отклонение: 71,5% нет; 20% ±0-15%; 6% ±15-30%; 2% ±30-50%; 0,5% ±50-60%. */
    public static double variation(Random r) {
        double x = r.nextDouble() * 100.0;
        double mag;
        if (x < 0.5) mag = 0.50 + r.nextDouble() * 0.10;
        else if (x < 2.5) mag = 0.30 + r.nextDouble() * 0.20;
        else if (x < 8.5) mag = 0.15 + r.nextDouble() * 0.15;
        else if (x < 28.5) mag = r.nextDouble() * 0.15;
        else return 1.0;
        return 1.0 + (r.nextBoolean() ? mag : -mag);
    }

    private static Reward chooseReward(Random r, double pts, int pricePeriod) {
        int roll = r.nextInt(100);
        int res = roll < 40 ? 0 : (roll < 70 ? 1 : (roll < 90 ? 2 : 3));
        while (res > 0 && Math.round(pts / price(res, pricePeriod)) < 1) res--;
        long units = Math.max(1, Math.round(pts / price(res, pricePeriod)));
        return new Reward(RES[res], (int) (units * RUNIT[res]));
    }

    private static double points(int kind, String target, int count, int heavy, int dist) {
        if (kind == 0) {
            double w = (count - heavy) + heavy * HEAVY_WEIGHT;
            return FEE[indexOf(target)] * w * (dist / 500.0) * pointsScale;
        }
        return goodValue(target) * count * (1.0 + 0.25 * dist / 500.0) * pointsScale;
    }

    public static List<Offer> offersFor(BlockPos pos, int period) {
        Random r = new Random(pos.asLong() * 31L + period * 7919L);
        int pp = (int) (((long) period * periodTicks) / PRICE_PERIOD);
        List<Offer> list = new ArrayList<>();
        for (int i = 0; i < offersPerBoard; i++) {
            double var = variation(r);
            CustomDef c = (!CUSTOM.isEmpty() && r.nextInt(4) == 0) ? CUSTOM.get(r.nextInt(CUSTOM.size())) : null;
            int kind, count, heavy, days, dist;
            String target;
            if (c != null) {
                kind = c.kind(); target = c.target(); count = c.count(); heavy = c.heavy(); days = c.days(); dist = c.minDist();
            } else {
                kind = r.nextInt(100) < 50 ? 0 : 1;
                dist = tierDist(r.nextInt(tiers.length));
                days = dist / 250 + 1 + r.nextInt(3);
                if (kind == 0) {
                    target = FILLINGS[r.nextInt(FILLINGS.length)];
                    count = 6 + r.nextInt(31);
                    heavy = r.nextInt(count / 4 + 1);
                } else {
                    int g = r.nextInt(GOODS.length);
                    target = GOODS[g];
                    int steps = (GOOD_MAX[g] - GOOD_MIN[g]) / GOOD_STEP[g];
                    count = GOOD_MIN[g] + r.nextInt(steps + 1) * GOOD_STEP[g];
                    heavy = 0;
                }
            }
            double pts = points(kind, target, count, heavy, dist) * var;
            Reward rw = (c != null && c.rewardId() != null) ? new Reward(c.rewardId(), c.rewardCount())
                    : chooseReward(r, pts, pp);
            list.add(new Offer(kind, target, count, heavy, days, dist, rw.id(), rw.count(), pts));
        }
        return list;
    }

    public static ItemStack makeCrate(Offer o, boolean heavy, int ox, int oz, long deadline, int stamp, double rw) {
        ItemStack s = new ItemStack(heavy ? TransportOffice.HEAVY_CRATE : TransportOffice.CRATE);
        NbtCompound d = new NbtCompound();
        d.putString("filling", o.target());
        d.putInt("ox", ox);
        d.putInt("oz", oz);
        d.putLong("deadline", deadline);
        d.putInt("stamp", stamp);
        d.putInt("minDist", o.minDist());
        d.putString("rid", o.rewardId());
        d.putDouble("rw", rw);
        s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(d));
        s.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(indexOf(o.target()) + 1));
        return s;
    }

    public static ItemStack makeWaybill(Offer o, int ox, int oz, long deadline) {
        ItemStack s = new ItemStack(TransportOffice.WAYBILL);
        NbtCompound d = new NbtCompound();
        d.putInt("kind", 1);
        d.putString("target", o.target());
        d.putInt("count", o.count());
        d.putInt("ox", ox);
        d.putInt("oz", oz);
        d.putLong("deadline", deadline);
        d.putInt("minDist", o.minDist());
        d.putString("rid", o.rewardId());
        d.putInt("rcount", o.rewardCount());
        s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(d));
        return s;
    }

    private static Text itemName(String id) {
        return Registries.ITEM.get(Identifier.of(id)).getName();
    }

    public static void showOffers(ServerWorld world, BlockPos pos, ServerPlayerEntity p) {
        int per = period(world);
        BoardBlockEntity be = world.getBlockEntity(pos) instanceof BoardBlockEntity b ? b : null;
        List<Offer> offers = offersFor(pos, per);
        p.sendMessage(Text.literal("══ Транспортная контора ══").formatted(Formatting.GOLD, Formatting.BOLD), false);
        for (int i = 0; i < offers.size(); i++) {
            Offer o = offers.get(i);
            MutableText line = Text.literal("№" + (i + 1) + "  ").formatted(Formatting.YELLOW);
            if (o.kind() == 0) {
                line.append(Text.literal(o.count() + " ящ. ").formatted(Formatting.WHITE))
                        .append(Text.translatable("filling.transport_office." + o.target()).formatted(Formatting.WHITE))
                        .append(Text.literal(" (тяжёлых: " + o.heavy() + "), ящики выдаются").formatted(Formatting.GRAY));
            } else {
                line.append(Text.literal("Доставить " + o.count() + " × ").formatted(Formatting.WHITE))
                        .append(itemName(o.target()).copy().formatted(Formatting.WHITE))
                        .append(Text.literal(" (товар ваш)").formatted(Formatting.GRAY));
            }
            line.append(Text.literal(" — от " + o.minDist() + " блоков, срок " + o.days() + " дн.  Награда: " + o.rewardCount() + " × ")
                    .formatted(Formatting.GRAY))
                    .append(itemName(o.rewardId()).copy().formatted(Formatting.GREEN))
                    .append(Text.literal("  "));
            if (be != null && be.isTaken(per, i)) {
                line.append(Text.literal("[выдан]").formatted(Formatting.DARK_GRAY));
            } else {
                String cmd = "/cargo take " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + i;
                line.append(Text.literal("[Взять]").setStyle(Style.EMPTY.withColor(Formatting.GREEN)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))));
            }
            p.sendMessage(line, false);
        }
        p.sendMessage(Text.literal("Присядьте и ткните в доску — курс очков. Сдача: груз и накладные в инвентаре (можно в ящиках), другая доска.")
                .formatted(Formatting.DARK_GRAY), false);
    }

    public static void showPrices(ServerWorld world, ServerPlayerEntity p) {
        int pp = (int) (world.getTime() / PRICE_PERIOD);
        p.sendMessage(Text.literal("══ Курс очков (меняется раз в 5 дней) ══").formatted(Formatting.GOLD, Formatting.BOLD), false);
        for (int i = 0; i < RES.length; i++) {
            String per = RUNIT[i] > 1 ? " за " + RUNIT[i] + " шт." : " за 1 шт.";
            p.sendMessage(itemName(RES[i]).copy().formatted(Formatting.WHITE)
                    .append(Text.literal(": " + price(i, pp) + " оч." + per + " (от " + (int) PMIN[i] + " до " + (int) PMAX[i] + ")")
                            .formatted(Formatting.GRAY)), false);
        }
    }

    /** Ближайший сундук рядом с доской (в радиусе 4 блоков). */
    private static Storage<ItemVariant> findChest(ServerWorld w, BlockPos board) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -2; dy <= 2; dy++) {
            BlockPos bp = board.add(dx, dy, dz);
            if (w.getBlockEntity(bp) instanceof ChestBlockEntity) {
                double d = bp.getSquaredDistance(board);
                if (d < bestD) { bestD = d; best = bp; }
            }
        }
        return best == null ? null : ItemStorage.SIDED.find(w, best, Direction.UP);
    }

    public static void takeOffer(ServerPlayerEntity p, BlockPos pos, int idx) {
        ServerWorld w = p.getServerWorld();
        if (p.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64
                || !(w.getBlockEntity(pos) instanceof BoardBlockEntity be)) {
            p.sendMessage(Text.literal("Подойдите к доске.").formatted(Formatting.RED), false);
            return;
        }
        int per = period(w);
        List<Offer> offers = offersFor(pos, per);
        if (idx < 0 || idx >= offers.size()) return;
        if (be.isTaken(per, idx)) {
            p.sendMessage(Text.literal("Этот заказ уже выдан.").formatted(Formatting.RED), false);
            return;
        }
        Offer o = offers.get(idx);
        be.markTaken(per, idx);
        long deadline = w.getTime() + o.days() * 24000L;
        if (o.kind() == 0) {
            int stamp = (int) Math.abs(pos.asLong() % 97) + idx;
            double units = (o.count() - o.heavy()) + o.heavy() * HEAVY_WEIGHT;
            double per1 = o.rewardCount() / units;
            Storage<ItemVariant> chest = findChest(w, pos);
            int toChest = 0, toPlayer = 0;
            for (int i = 0; i < o.count(); i++) {
                boolean heavy = i < o.heavy();
                ItemStack crate = makeCrate(o, heavy, pos.getX(), pos.getZ(), deadline, stamp,
                        per1 * (heavy ? HEAVY_WEIGHT : 1.0));
                long moved = 0;
                if (chest != null) {
                    try (Transaction t = Transaction.openOuter()) {
                        moved = chest.insert(ItemVariant.of(crate), crate.getCount(), t);
                        t.commit();
                    }
                }
                if (moved > 0) {
                    toChest++;
                } else {
                    p.getInventory().offerOrDrop(crate);
                    toPlayer++;
                }
            }
            if (chest == null) {
                p.sendMessage(Text.literal("Рядом с доской нет сундука — ящики выданы вам в руки.").formatted(Formatting.GRAY), false);
            }
            if (toChest > 0) {
                p.sendMessage(Text.literal("Ящики сложены в сундук у доски: " + toChest
                        + (toPlayer > 0 ? ", остальные (" + toPlayer + ") у вас." : ".")).formatted(Formatting.GRAY), false);
            }
            p.sendMessage(Text.literal("Заказ принят: " + o.count() + " ящиков. Срок — " + o.days() + " дн.").formatted(Formatting.GREEN), false);
        } else {
            p.getInventory().offerOrDrop(makeWaybill(o, pos.getX(), pos.getZ(), deadline));
            p.sendMessage(Text.literal("Накладная выдана. Соберите товар и довезите. Срок — " + o.days() + " дн.").formatted(Formatting.GREEN), false);
        }
    }

    // ---------- товар в инвентаре и внутри ящиков ----------
    private static boolean isGood(ItemStack s, String target) {
        return !(s.getItem() instanceof CrateItem) && !(s.getItem() instanceof WaybillItem)
                && Registries.ITEM.getId(s.getItem()).toString().equals(target);
    }

    private static int countGoods(PlayerInventory inv, String target) {
        int n = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty()) continue;
            if (isGood(s, target)) n += s.getCount();
            if (s.getItem() instanceof CrateItem && !data(s).contains("deadline")) {
                ContainerComponent cc = s.get(DataComponentTypes.CONTAINER);
                if (cc != null) for (ItemStack t : cc.stream().toList()) if (!t.isEmpty() && isGood(t, target)) n += t.getCount();
            }
        }
        return n;
    }

    private static void removeGoods(PlayerInventory inv, String target, int n) {
        for (int i = 0; i < inv.size() && n > 0; i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty() || !isGood(s, target)) continue;
            int take = Math.min(n, s.getCount());
            s.decrement(take);
            n -= take;
        }
        for (int i = 0; i < inv.size() && n > 0; i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty() || !(s.getItem() instanceof CrateItem) || data(s).contains("deadline")) continue;
            ContainerComponent cc = s.get(DataComponentTypes.CONTAINER);
            if (cc == null) continue;
            List<ItemStack> list = new ArrayList<>();
            for (ItemStack t : cc.stream().toList()) list.add(t.copy());
            boolean changed = false;
            for (ItemStack t : list) {
                if (n <= 0) break;
                if (t.isEmpty() || !isGood(t, target)) continue;
                int take = Math.min(n, t.getCount());
                t.decrement(take);
                n -= take;
                changed = true;
            }
            if (changed) s.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(list));
        }
    }

    private static void giveItem(ServerPlayerEntity p, String id, int count) {
        Item item = Registries.ITEM.get(Identifier.of(id));
        while (count > 0) {
            int c = Math.min(count, item.getMaxCount());
            p.getInventory().offerOrDrop(new ItemStack(item, c));
            count -= c;
        }
    }

    public static void deliver(ServerWorld world, BlockPos pos, ServerPlayerEntity p) {
        PlayerInventory inv = p.getInventory();
        Map<String, Double> rewards = new HashMap<>();
        int done = 0, close = 0, expired = 0;

        // 1) Выданные (опечатанные) ящики
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!(s.getItem() instanceof CrateItem)) continue;
            NbtCompound d = data(s);
            if (!d.contains("deadline")) continue;
            int n = s.getCount();
            if (world.getTime() > d.getLong("deadline")) { expired += n; continue; }
            double dist = Math.hypot(d.getInt("ox") - pos.getX(), d.getInt("oz") - pos.getZ());
            if (dist < d.getInt("minDist")) { close += n; continue; }
            rewards.merge(d.getString("rid"), d.getDouble("rw") * n, Double::sum);
            done += n;
            inv.setStack(i, ItemStack.EMPTY);
        }

        // 2) Накладные на товар
        for (int i = 0; i < inv.size(); i++) {
            ItemStack w = inv.getStack(i);
            if (!(w.getItem() instanceof WaybillItem)) continue;
            NbtCompound d = data(w);
            if (!d.contains("kind")) continue;
            if (world.getTime() > d.getLong("deadline")) { expired++; continue; }
            double dist = Math.hypot(d.getInt("ox") - pos.getX(), d.getInt("oz") - pos.getZ());
            if (dist < d.getInt("minDist")) { close++; continue; }
            int need = d.getInt("count");
            String target = d.getString("target");
            int have = countGoods(inv, target);
            if (have < need) {
                p.sendMessage(Text.literal("Накладная: не хватает товара (" + have + " из " + need + ").").formatted(Formatting.RED), false);
                continue;
            }
            removeGoods(inv, target, need);
            inv.setStack(i, ItemStack.EMPTY);
            rewards.merge(d.getString("rid"), (double) d.getInt("rcount"), Double::sum);
            done += need;
        }

        if (close > 0) p.sendMessage(Text.literal("Слишком близко к месту отправки (позиций не принято: " + close + ").").formatted(Formatting.RED), false);
        if (expired > 0) p.sendMessage(Text.literal("Просрочено позиций: " + expired).formatted(Formatting.RED), false);
        if (done == 0) return;
        for (Map.Entry<String, Double> e : rewards.entrySet()) {
            int cnt = (int) Math.max(1, Math.round(e.getValue()));
            giveItem(p, e.getKey(), cnt);
            p.sendMessage(Text.literal("Получено: " + cnt + " × ").formatted(Formatting.GOLD).append(itemName(e.getKey())), false);
        }
    }

    // ---------- настройки ----------
    public static void loadCustom() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        Path cfg = dir.resolve("transport_office.json");
        Path orders = dir.resolve("transport_office_orders.json");
        try {
            if (!Files.exists(cfg)) {
                Files.writeString(cfg, "{\n  \"distanceTiers\": [200, 500, 1000, 1500],\n  \"pointsScale\": 1.0,\n  \"periodDays\": 5,\n  \"offersPerBoard\": 4\n}\n");
            }
            JsonObject c = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
            if (c.has("distanceTiers")) {
                JsonArray a = c.getAsJsonArray("distanceTiers");
                if (a.size() > 0) {
                    tiers = new int[a.size()];
                    for (int i = 0; i < a.size(); i++) tiers[i] = a.get(i).getAsInt();
                }
            }
            if (c.has("pointsScale")) pointsScale = c.get("pointsScale").getAsDouble();
            if (c.has("periodDays")) periodTicks = Math.max(1, c.get("periodDays").getAsInt()) * 24000L;
            if (c.has("offersPerBoard")) offersPerBoard = Math.max(1, Math.min(8, c.get("offersPerBoard").getAsInt()));
        } catch (Exception ex) {
            System.err.println("[transport_office] ошибка transport_office.json: " + ex);
        }
        try {
            if (!Files.exists(orders)) {
                Files.writeString(orders, "[\n  {\"kind\": \"items\", \"target\": \"minecraft:iron_sword\", \"count\": 40, \"days\": 8, \"minDist\": 1000},\n"
                        + "  {\"kind\": \"issued\", \"target\": \"coal\", \"count\": 24, \"heavy\": 4, \"days\": 5, \"minDist\": 500,\n"
                        + "   \"rewardItem\": \"minecraft:diamond\", \"rewardCount\": 3}\n]\n");
            }
            JsonArray arr = JsonParser.parseString(Files.readString(orders)).getAsJsonArray();
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                String k = o.has("kind") ? o.get("kind").getAsString() : "issued";
                int kind = k.equals("issued") ? 0 : 1;
                CUSTOM.add(new CustomDef(kind, o.get("target").getAsString(), o.get("count").getAsInt(),
                        o.has("heavy") ? o.get("heavy").getAsInt() : 0,
                        o.has("days") ? o.get("days").getAsInt() : 5,
                        o.has("minDist") ? o.get("minDist").getAsInt() : tiers[0],
                        o.has("rewardItem") ? o.get("rewardItem").getAsString() : null,
                        o.has("rewardCount") ? o.get("rewardCount").getAsInt() : 0));
            }
        } catch (Exception ex) {
            System.err.println("[transport_office] ошибка transport_office_orders.json: " + ex);
        }
    }
}
