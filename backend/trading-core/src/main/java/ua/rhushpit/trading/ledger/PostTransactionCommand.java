package ua.rhushpit.trading.ledger;

import java.util.List;
import java.util.UUID;
import lombok.NonNull;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;

public record PostTransactionCommand(
        @NonNull String reference,
        @NonNull TransactionType type,
        @NonNull List<EntryLine> entries) {

    public PostTransactionCommand {
        if (reference.isBlank()) {
            throw new IllegalArgumentException("Reference must not be blank");
        }
        entries = List.copyOf(entries);
    }

    public record EntryLine(
            @NonNull UUID accountId,
            @NonNull Direction direction,
            long amount,
            @NonNull EntryType type) {}
}
