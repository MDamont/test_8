package com.transportoffice;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class TransportOffice implements ModInitializer {
    public static final String MOD_ID = "transport_office";
    public static Block BOARD, CRATE_BLOCK, HEAVY_CRATE_BLOCK;
    public static BlockEntityType<BoardBlockEntity> BOARD_BE;
    public static BlockEntityType<CrateBlockEntity> CRATE_BE;
    public static Item BOARD_ITEM, CRATE, HEAVY_CRATE, WAYBILL;

    public static Identifier id(String path) { return Identifier.of(MOD_ID, path); }

    public static boolean isHeavy(ItemStack s) {
        return s.getItem() instanceof CrateItem c && c.heavy;
    }

    /** Ящик «с грузом»: выданный контрактный или с предметами внутри. */
    public static boolean isLoaded(ItemStack s) {
        if (!(s.getItem() instanceof CrateItem)) return false;
        if (Cargo.data(s).contains("deadline")) return true;
        ContainerComponent cc = s.get(DataComponentTypes.CONTAINER);
        return cc != null && cc.stream().anyMatch(t -> !t.isEmpty());
    }

    @Override
    public void onInitialize() {
        BOARD = Registry.register(Registries.BLOCK, id("transport_board"),
                new BoardBlock(AbstractBlock.Settings.create().strength(2.0f).sounds(BlockSoundGroup.WOOD)));
        BOARD_ITEM = Registry.register(Registries.ITEM, id("transport_board"), new BlockItem(BOARD, new Item.Settings()));

        CRATE_BLOCK = Registry.register(Registries.BLOCK, id("crate"),
                new CrateBlock(AbstractBlock.Settings.create().strength(1.5f).sounds(BlockSoundGroup.WOOD).dropsNothing(), false));
        HEAVY_CRATE_BLOCK = Registry.register(Registries.BLOCK, id("heavy_crate"),
                new CrateBlock(AbstractBlock.Settings.create().strength(2.5f).sounds(BlockSoundGroup.WOOD).dropsNothing(), true));
        CRATE = Registry.register(Registries.ITEM, id("crate"), new CrateItem(CRATE_BLOCK, new Item.Settings().maxCount(3), false));
        HEAVY_CRATE = Registry.register(Registries.ITEM, id("heavy_crate"), new CrateItem(HEAVY_CRATE_BLOCK, new Item.Settings().maxCount(1), true));
        WAYBILL = Registry.register(Registries.ITEM, id("waybill"), new WaybillItem(new Item.Settings().maxCount(1)));

        BOARD_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, id("transport_board"),
                BlockEntityType.Builder.create(BoardBlockEntity::new, BOARD).build());
        CRATE_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, id("crate"),
                BlockEntityType.Builder.create(CrateBlockEntity::new, CRATE_BLOCK, HEAVY_CRATE_BLOCK).build());

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(e -> {
            e.add(BOARD_ITEM);
            e.add(CRATE);
            e.add(HEAVY_CRATE);
            e.add(WAYBILL);
        });

        PayloadTypeRegistry.playS2C().register(CarryPayload.ID, CarryPayload.CODEC);
        Cargo.loadCustom();

        // ===== Ящики вне инвентаря =====
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int tick = server.getTicks();
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                // Любой ящик, попавший в инвентарь (например, шифт-кликом из сундука), сразу уходит в руки
                if (!p.isCreative()) {
                    PlayerInventory inv = p.getInventory();
                    for (int i = 0; i < PlayerInventory.MAIN_SIZE; i++) {
                        ItemStack s = inv.getStack(i);
                        if (!(s.getItem() instanceof CrateItem)) continue;
                        String err = null;
                        while (!s.isEmpty()) {
                            ItemStack one = s.copyWithCount(1);
                            err = Carry.canTake(p, one);
                            if (err != null) break;
                            Carry.add(p, one);
                            s.decrement(1);
                        }
                        if (!s.isEmpty()) {
                            p.dropItem(s.copy(), false);
                            inv.setStack(i, ItemStack.EMPTY);
                            p.sendMessage(Text.literal(err == null ? "Ящик не поместился в руки." : err).formatted(Formatting.RED), true);
                        }
                    }
                }
                // Замедление (только оно)
                if (tick % 4 == 0 && Carry.isCarrying(p)) {
                    int amp = -1;
                    int loadedLight = 0;
                    for (ItemStack s : Carry.list(p)) {
                        if (isHeavy(s)) amp = isLoaded(s) ? 1 : 0;
                        else if (isLoaded(s)) loadedLight++;
                    }
                    if (loadedLight >= 3) amp = Math.max(amp, 1);
                    else if (loadedLight >= 1) amp = Math.max(amp, 0);
                    if (amp >= 0) p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 20, amp, true, false, true));
                }
            }
            if (tick % 200 == 0) {
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) Carry.sync(p);
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Carry.syncTo(handler.getPlayer(), server));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Carry.dropAll(handler.getPlayer()));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity sp) Carry.dropAll(sp);
        });

        // Шифт — поставить или сложить в хранилище, без шифта — взять ящик. Руки заняты — больше ничего не использовать.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (hand != Hand.MAIN_HAND || !Carry.carrying(player)) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            ServerPlayerEntity sp = (ServerPlayerEntity) player;
            BlockPos pos = hit.getBlockPos();
            BlockState bs = world.getBlockState(pos);
            if (player.isSneaking()) {
                if (!(bs.getBlock() instanceof CrateBlock)) {
                    Storage<ItemVariant> st = ItemStorage.SIDED.find(world, pos, hit.getSide());
                    if (st != null) {
                        storeAll(sp, st);
                        return ActionResult.SUCCESS;
                    }
                }
                placeOne(sp, hit);
                return ActionResult.SUCCESS;
            }
            if (bs.getBlock() instanceof CrateBlock) {
                Carry.takeBlock(sp, world, pos);
                return ActionResult.SUCCESS;
            }
            ActionResult r = bs.onUse(world, player, hit); // сундук, доска и т.п. открываются как обычно
            return r.isAccepted() ? r : ActionResult.FAIL;
        });
        UseItemCallback.EVENT.register((player, world, hand) ->
                (hand == Hand.MAIN_HAND && Carry.carrying(player))
                        ? TypedActionResult.fail(player.getStackInHand(hand))
                        : TypedActionResult.pass(player.getStackInHand(hand)));
        AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) ->
                Carry.carrying(player) ? ActionResult.FAIL : ActionResult.PASS);
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                Carry.carrying(player) ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (hand != Hand.MAIN_HAND || !Carry.carrying(player)) return ActionResult.PASS;
            if (player.isSneaking() && entity instanceof Inventory inv) {
                if (world.isClient) return ActionResult.SUCCESS;
                storeAll((ServerPlayerEntity) player, InventoryStorage.of(inv, null));
                return ActionResult.SUCCESS;
            }
            return entity instanceof MerchantEntity ? ActionResult.PASS : ActionResult.FAIL;
        });

        // Творческий режим: ящик в руке, шифт + клик по сундуку = положить внутрь
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            ItemStack held = player.getStackInHand(hand);
            if (!(held.getItem() instanceof CrateItem) || !player.isSneaking()) return ActionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            if (world.getBlockState(pos).getBlock() instanceof CrateBlock) return ActionResult.PASS;
            Storage<ItemVariant> st = ItemStorage.SIDED.find(world, pos, hit.getSide());
            if (st == null) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            return deposit(player, held, st);
        });

        // /cargo take x y z номер  (вызывается кликом в чате)
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) ->
                dispatcher.register(CommandManager.literal("cargo")
                        .then(CommandManager.literal("take")
                                .then(CommandManager.argument("x", IntegerArgumentType.integer())
                                        .then(CommandManager.argument("y", IntegerArgumentType.integer())
                                                .then(CommandManager.argument("z", IntegerArgumentType.integer())
                                                        .then(CommandManager.argument("n", IntegerArgumentType.integer(0, 7))
                                                                .executes(ctx -> {
                                                                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                                                                    BlockPos pos = new BlockPos(
                                                                            IntegerArgumentType.getInteger(ctx, "x"),
                                                                            IntegerArgumentType.getInteger(ctx, "y"),
                                                                            IntegerArgumentType.getInteger(ctx, "z"));
                                                                    Cargo.takeOffer(p, pos, IntegerArgumentType.getInteger(ctx, "n"));
                                                                    return 1;
                                                                }))))))));
    }

    public static ActionResult deposit(PlayerEntity player, ItemStack held, Storage<ItemVariant> st) {
        long moved;
        try (Transaction t = Transaction.openOuter()) {
            moved = st.insert(ItemVariant.of(held), held.getCount(), t);
            t.commit();
        }
        if (moved <= 0) {
            player.sendMessage(Text.literal("Нет места для ящика.").formatted(Formatting.RED), true);
            return ActionResult.FAIL;
        }
        if (!player.isCreative()) held.decrement((int) moved);
        return ActionResult.SUCCESS;
    }

    /** Сложить все несомые ящики в хранилище (сундук, бочка, лодка…), сколько влезет. */
    private static void storeAll(ServerPlayerEntity sp, Storage<ItemVariant> st) {
        java.util.List<ItemStack> l = Carry.list(sp);
        int stored = 0;
        for (int i = l.size() - 1; i >= 0; i--) {
            ItemStack s = l.get(i);
            long moved;
            try (Transaction t = Transaction.openOuter()) {
                moved = st.insert(ItemVariant.of(s), 1, t);
                if (moved > 0) t.commit();
            }
            if (moved > 0) {
                l.remove(i);
                stored++;
            }
        }
        if (stored > 0) Carry.sync(sp);
        else sp.sendMessage(Text.literal("Здесь нет места для ящика (или это не хранилище).").formatted(Formatting.RED), true);
    }

    /** Поставить верхний из несомых ящиков туда, куда смотрит игрок. */
    private static void placeOne(ServerPlayerEntity sp, net.minecraft.util.hit.BlockHitResult hit) {
        java.util.List<ItemStack> l = Carry.list(sp);
        if (l.isEmpty()) return;
        ItemStack top = l.get(l.size() - 1).copy();
        ItemStack prev = sp.getOffHandStack().copy();
        sp.equipStack(EquipmentSlot.OFFHAND, top);
        ActionResult r = sp.getOffHandStack().useOnBlock(new ItemUsageContext(sp, Hand.OFF_HAND, hit));
        sp.equipStack(EquipmentSlot.OFFHAND, prev);
        if (r.isAccepted()) {
            l.remove(l.size() - 1);
            Carry.sync(sp);
        } else {
            sp.sendMessage(Text.literal("Сюда ящик не поставить.").formatted(Formatting.RED), true);
        }
    }
}
