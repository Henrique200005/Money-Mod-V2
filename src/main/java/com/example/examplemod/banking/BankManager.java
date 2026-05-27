package com.example.examplemod.banking;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class BankManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "moneymod_bank.json";

    private static Path loadedPath;
    private static BankState state = new BankState();

    private BankManager() {
    }

    public static void setBanker(MinecraftServer server, ServerPlayer player) {
        load(server);
        state.bankerId = player.getUUID().toString();
        state.bankerName = player.getGameProfile().getName();
        save(server);
    }

    public static boolean isBanker(MinecraftServer server, ServerPlayer player) {
        load(server);
        return state.bankerId != null && state.bankerId.equals(player.getUUID().toString());
    }

    public static String bankerName(MinecraftServer server) {
        load(server);
        return state.bankerName;
    }

    public static Loan createDailyLoan(MinecraftServer server, ServerPlayer borrower, double value, double taxValue) {
        return createLoan(server, borrower, value, 0, taxValue, 1);
    }

    public static Loan createScheduledLoan(MinecraftServer server, ServerPlayer borrower, double value, int dateDays, double taxValue, int taxAfterDays) {
        return createLoan(server, borrower, value, dateDays, taxValue, taxAfterDays);
    }

    public static List<Loan> activeLoansFor(MinecraftServer server, UUID borrowerId) {
        load(server);
        return state.loans.stream()
                .filter(loan -> !loan.closed && Objects.equals(loan.borrowerId, borrowerId.toString()))
                .toList();
    }

    public static long totalDueNow(MinecraftServer server, UUID borrowerId) {
        return activeLoansFor(server, borrowerId).stream()
                .mapToLong(BankManager::dueNow)
                .sum();
    }

    public static PaymentResult closeActiveLoans(MinecraftServer server, ServerPlayer borrower) {
        load(server);
        List<Loan> loans = activeLoansFor(server, borrower.getUUID());
        long total = loans.stream().mapToLong(BankManager::dueNow).sum();
        long today = today();

        for (Loan loan : loans) {
            loan.closed = true;
            loan.closedDay = today;
            loan.closedAmount = dueNow(loan);
        }

        if (!loans.isEmpty()) {
            save(server);
        }

        return new PaymentResult(loans.size(), total);
    }

    public static long dueNow(Loan loan) {
        long daysElapsed = Math.max(0, today() - loan.issuedDay);
        long taxableDays = Math.max(0, daysElapsed - loan.dateDays);
        long taxPeriods = taxableDays / Math.max(1, loan.taxAfterDays);
        return Math.round(loan.value + (loan.taxValue * taxPeriods));
    }

    public static String describeLoan(Loan loan) {
        return "Loan #" + loan.id
                + ": value " + loan.value
                + ", due now " + dueNow(loan)
                + ", tax " + loan.taxValue
                + " every " + loan.taxAfterDays + " real day(s)"
                + (loan.dateDays > 0 ? " after " + loan.dateDays + " real day(s)" : "");
    }

    private static Loan createLoan(MinecraftServer server, ServerPlayer borrower, double value, int dateDays, double taxValue, int taxAfterDays) {
        load(server);

        Loan loan = new Loan();
        loan.id = ++state.lastLoanId;
        loan.borrowerId = borrower.getUUID().toString();
        loan.borrowerName = borrower.getGameProfile().getName();
        loan.value = value;
        loan.dateDays = Math.max(0, dateDays);
        loan.taxValue = taxValue;
        loan.taxAfterDays = Math.max(1, taxAfterDays);
        loan.issuedDay = today();
        loan.closed = false;

        state.loans.add(loan);
        save(server);
        return loan;
    }

    private static void load(MinecraftServer server) {
        Path path = dataPath(server);
        if (path.equals(loadedPath)) {
            return;
        }

        loadedPath = path;
        state = new BankState();

        if (!Files.exists(path)) {
            return;
        }

        try {
            String json = Files.readString(path);
            BankState loaded = GSON.fromJson(json, BankState.class);
            if (loaded != null) {
                state = loaded;
            }
            if (state.loans == null) {
                state.loans = new ArrayList<>();
            }
        } catch (IOException | JsonSyntaxException ignored) {
            state = new BankState();
        }
    }

    private static void save(MinecraftServer server) {
        Path path = dataPath(server);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(state));
        } catch (IOException ignored) {
        }
    }

    private static Path dataPath(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
    }

    private static long today() {
        return LocalDate.now(ZoneId.systemDefault()).toEpochDay();
    }

    private static final class BankState {
        String bankerId;
        String bankerName;
        int lastLoanId;
        List<Loan> loans = new ArrayList<>();
    }

    public static final class Loan {
        public int id;
        public String borrowerId;
        public String borrowerName;
        public double value;
        public int dateDays;
        public double taxValue;
        public int taxAfterDays;
        public long issuedDay;
        public boolean closed;
        public long closedDay;
        public long closedAmount;
    }

    public record PaymentResult(int closedLoans, long totalDue) {
    }
}
