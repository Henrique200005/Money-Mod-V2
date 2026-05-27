package com.example.examplemod.banking;

import com.example.examplemod.MoneyMOD;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MoneyTracking {
    private static final Map<UUID, DropInfo> DROPPED_MONEY = new HashMap<>();

    private MoneyTracking() {
    }

    @SubscribeEvent
    public static void onMoneyDropped(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }

        ItemEntity itemEntity = event.getEntity();
        long amount = stackValue(itemEntity.getItem());
        if (amount <= 0) {
            return;
        }

        DROPPED_MONEY.put(itemEntity.getUUID(), new DropInfo(
                player.getUUID(),
                player.getGameProfile().getName(),
                amount));
    }

    @SubscribeEvent
    public static void onMoneyPickedUp(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer receiver)) {
            return;
        }

        DropInfo drop = DROPPED_MONEY.remove(event.getItemEntity().getUUID());
        if (drop == null || drop.playerId().equals(receiver.getUUID())) {
            return;
        }

        long amount = stackValue(event.getOriginalStack());
        if (amount <= 0) {
            amount = drop.amount();
        }

        TransactionLogger.playerToPlayer(
                receiver.server,
                drop.playerName(),
                drop.playerId().toString(),
                receiver,
                amount,
                "Money picked up from a player drop");
    }

    private static long stackValue(ItemStack stack) {
        int coinValue = coinValue(stack.getItem());
        return coinValue <= 0 ? 0 : (long) coinValue * stack.getCount();
    }

    private static int coinValue(Item item) {
        if (item == MoneyMOD.COIN_1.get()) {
            return 1;
        }
        if (item == MoneyMOD.COIN_5.get()) {
            return 5;
        }
        if (item == MoneyMOD.COIN_10.get()) {
            return 10;
        }
        if (item == MoneyMOD.COIN_20.get()) {
            return 20;
        }
        if (item == MoneyMOD.COIN_50.get()) {
            return 50;
        }
        if (item == MoneyMOD.COIN_100.get()) {
            return 100;
        }
        return 0;
    }

    private record DropInfo(UUID playerId, String playerName, long amount) {
    }
}
