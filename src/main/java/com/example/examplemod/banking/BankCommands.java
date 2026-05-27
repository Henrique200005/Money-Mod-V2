package com.example.examplemod.banking;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

public final class BankCommands {
    private BankCommands() {
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("set")
                .requires(source -> source.hasPermission(4))
                .then(Commands.literal("banker")
                        .executes(context -> setBanker(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> setBanker(context.getSource(), EntityArgument.getPlayer(context, "player"))))));

        dispatcher.register(Commands.literal("loan")
                .requires(BankCommands::isBanker)
                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("tax", DoubleArgumentType.doubleArg(0))
                                        .executes(context -> createDailyLoan(
                                                context.getSource(),
                                                DoubleArgumentType.getDouble(context, "value"),
                                                EntityArgument.getPlayer(context, "player"),
                                                DoubleArgumentType.getDouble(context, "tax"))))
                                .then(Commands.argument("date", IntegerArgumentType.integer(0))
                                        .then(Commands.argument("taxvalue", DoubleArgumentType.doubleArg(0))
                                                .then(Commands.argument("taxafter", IntegerArgumentType.integer(1))
                                                        .executes(context -> createScheduledLoan(
                                                                context.getSource(),
                                                                DoubleArgumentType.getDouble(context, "value"),
                                                                EntityArgument.getPlayer(context, "player"),
                                                                IntegerArgumentType.getInteger(context, "date"),
                                                                DoubleArgumentType.getDouble(context, "taxvalue"),
                                                                IntegerArgumentType.getInteger(context, "taxafter")))))))));

        dispatcher.register(Commands.literal("payment")
                .requires(BankCommands::isBanker)
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> payment(context.getSource(), EntityArgument.getPlayer(context, "player")))));

        dispatcher.register(Commands.literal("loans")
                .executes(context -> showOwnLoans(context.getSource()))
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(BankCommands::isBanker)
                        .executes(context -> showLoans(context.getSource(), EntityArgument.getPlayer(context, "player")))));
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        MinecraftServer server = player.server;
        List<BankManager.Loan> loans = BankManager.activeLoansFor(server, player.getUUID());
        if (!loans.isEmpty()) {
            long total = loans.stream().mapToLong(BankManager::dueNow).sum();
            player.sendSystemMessage(Component.literal("You have " + loans.size() + " active loan(s). Total due now: " + total + ". Use /loans to see details.")
                    .withStyle(ChatFormatting.RED));
        }
    }

    private static int setBanker(CommandSourceStack source, ServerPlayer player) {
        BankManager.setBanker(source.getServer(), player);
        source.sendSuccess(() -> Component.literal(player.getGameProfile().getName() + " is now the banker.").withStyle(ChatFormatting.GREEN), true);
        player.sendSystemMessage(Component.literal("You are now the server banker.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int createDailyLoan(CommandSourceStack source, double value, ServerPlayer borrower, double taxValue) {
        BankManager.Loan loan = BankManager.createDailyLoan(source.getServer(), borrower, value, taxValue);
        long due = BankManager.dueNow(loan);
        TransactionLogger.bankToPlayer(source.getServer(), borrower, due, "Loan #" + loan.id + " created. Money must be dropped manually by the banker.");

        source.sendSuccess(() -> Component.literal("Loan #" + loan.id + " created for " + borrower.getGameProfile().getName() + ". Value: " + value + ". Daily tax: " + taxValue + ". Due now: " + due + ".").withStyle(ChatFormatting.GREEN), true);
        borrower.sendSystemMessage(Component.literal("A banker created loan #" + loan.id + " for you. Value: " + value + ". Daily tax: " + taxValue + ". Due now: " + due + ".").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int createScheduledLoan(CommandSourceStack source, double value, ServerPlayer borrower, int dateDays, double taxValue, int taxAfterDays) {
        BankManager.Loan loan = BankManager.createScheduledLoan(source.getServer(), borrower, value, dateDays, taxValue, taxAfterDays);
        long due = BankManager.dueNow(loan);
        TransactionLogger.bankToPlayer(source.getServer(), borrower, due, "Loan #" + loan.id + " created. Money must be dropped manually by the banker.");

        source.sendSuccess(() -> Component.literal("Loan #" + loan.id + " created for " + borrower.getGameProfile().getName() + ". Value: " + value + ". Tax: " + taxValue + " every " + taxAfterDays + " real day(s) after " + dateDays + " real day(s). Due now: " + due + ".").withStyle(ChatFormatting.GREEN), true);
        borrower.sendSystemMessage(Component.literal("A banker created loan #" + loan.id + " for you. Value: " + value + ". Tax: " + taxValue + " every " + taxAfterDays + " real day(s) after " + dateDays + " real day(s). Due now: " + due + ".").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int payment(CommandSourceStack source, ServerPlayer borrower) {
        BankManager.PaymentResult result = BankManager.closeActiveLoans(source.getServer(), borrower);
        if (result.closedLoans() == 0) {
            source.sendFailure(Component.literal(borrower.getGameProfile().getName() + " has no active loans.").withStyle(ChatFormatting.GREEN));
            return 0;
        }

        String message = "Payment closed for " + borrower.getGameProfile().getName() + ". Total due: " + result.totalDue() + ". Closed loan(s): " + result.closedLoans() + ".";
        TransactionLogger.playerToBank(source.getServer(), borrower, result.totalDue(), "Payment closed by banker. Money must be dropped manually by the player.");
        source.sendSuccess(() -> Component.literal(message).withStyle(ChatFormatting.GREEN), true);
        borrower.sendSystemMessage(Component.literal("Your payment was closed by the banker. Total due: " + result.totalDue() + ". Closed loan(s): " + result.closedLoans() + ".").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int showOwnLoans(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return showLoans(source, source.getPlayerOrException());
    }

    private static int showLoans(CommandSourceStack source, ServerPlayer borrower) {
        List<BankManager.Loan> loans = BankManager.activeLoansFor(source.getServer(), borrower.getUUID());
        if (loans.isEmpty()) {
            source.sendSuccess(() -> Component.literal(borrower.getGameProfile().getName() + " has no active loans.").withStyle(ChatFormatting.GREEN), false);
            return 0;
        }

        long total = loans.stream().mapToLong(BankManager::dueNow).sum();
        source.sendSuccess(() -> Component.literal(borrower.getGameProfile().getName() + " has " + loans.size() + " active loan(s). Total due now: " + total + ".").withStyle(ChatFormatting.RED), false);
        for (BankManager.Loan loan : loans) {
            source.sendSuccess(() -> Component.literal(BankManager.describeLoan(loan)).withStyle(ChatFormatting.RED), false);
        }
        return loans.size();
    }

    private static boolean isBanker(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            return BankManager.isBanker(source.getServer(), player);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) {
            return false;
        }
    }

}
