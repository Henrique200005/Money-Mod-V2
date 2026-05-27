package com.example.examplemod.banking;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

public final class TransactionLogger {
    private static final Gson GSON = new GsonBuilder().create();
    private static final String FILE_NAME = "moneymod_transactions.jsonl";

    private TransactionLogger() {
    }

    public static void bankToPlayer(MinecraftServer server, ServerPlayer player, long amount, String details) {
        write(server, new Transaction(
                Instant.now().toString(),
                "BANK_TO_PLAYER",
                "BANK",
                "bank",
                player.getGameProfile().getName(),
                player.getUUID().toString(),
                amount,
                details));
    }

    public static void playerToBank(MinecraftServer server, ServerPlayer player, long amount, String details) {
        write(server, new Transaction(
                Instant.now().toString(),
                "PLAYER_TO_BANK",
                player.getGameProfile().getName(),
                player.getUUID().toString(),
                "BANK",
                "bank",
                amount,
                details));
    }

    public static void playerToPlayer(MinecraftServer server, ServerPlayer from, ServerPlayer to, long amount, String details) {
        playerToPlayer(server, from.getGameProfile().getName(), from.getUUID().toString(), to, amount, details);
    }

    public static void playerToPlayer(MinecraftServer server, String fromName, String fromId, ServerPlayer to, long amount, String details) {
        write(server, new Transaction(
                Instant.now().toString(),
                "PLAYER_TO_PLAYER",
                fromName,
                fromId,
                to.getGameProfile().getName(),
                to.getUUID().toString(),
                amount,
                details));
    }

    private static void write(MinecraftServer server, Transaction transaction) {
        Path path = server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(
                    path,
                    GSON.toJson(transaction) + System.lineSeparator(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }

    private record Transaction(
            String timestamp,
            String type,
            String fromName,
            String fromId,
            String toName,
            String toId,
            long amount,
            String details) {
    }
}
