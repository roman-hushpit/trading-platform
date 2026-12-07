package ua.rhushpit.trading.ledger.internal.domain;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.NonNull;
import ua.rhushpit.trading.ledger.internal.exception.UnbalancedTransactionException;

public record Transaction(
        @NonNull String reference,
        @NonNull TransactionType type,
        @NonNull List<Entry> entries) {

    public Transaction {
        entries = List.copyOf(entries);
        validateEntries(entries);
    }

    private static void validateEntries(List<Entry> entries) {
        if (entries.size() < 2) {
            throw new UnbalancedTransactionException(
                    "Entries must not be empty and at least 2 entries should be present");
        }
        entries.forEach(entry -> {
            if (entry.amount() <= 0) {
                throw new UnbalancedTransactionException("Amount must be greater than 0");
            }
        });
        Map<String, List<Entry>> assetGroups = entries.stream()
                .collect(Collectors.groupingBy(entry -> entry.account().assetCode(), Collectors.toList()));
        assetGroups.forEach((_, assetEntries) -> {
            verifyZeroSumBalance(assetEntries);
        });
    }

    private static void verifyZeroSumBalance(List<Entry> assetEntries) {
        long debit = 0;
        long credit = 0;
        for (Entry entry : assetEntries) {
            if (entry.direction() == Direction.DEBIT) {
                debit = Math.addExact(debit, entry.amount());
            } else {
                credit = Math.addExact(credit, entry.amount());
            }
        }
        if (debit != credit) {
            throw new UnbalancedTransactionException("Debit and credit must be equal");
        }
    }

    public enum TransactionType {
        DEPOSIT,
        ORDER_HOLD,
        TRADE,
        HOLD_RELEASE
    }
}
