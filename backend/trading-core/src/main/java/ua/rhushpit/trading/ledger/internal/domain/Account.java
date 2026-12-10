package ua.rhushpit.trading.ledger.internal.domain;

import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.NonNull;
import ua.rhushpit.trading.ledger.exception.InsufficientFundsException;

@Builder(toBuilder = true)
public record Account(
        @NonNull UUID id,
        @NonNull Purpose purpose,
        @NonNull String assetCode,
        long balance,
        @NonNull Direction normalBalance) {

    public enum Purpose {
        TREASURY,
        FEES,
        HOLD,
        USER;

        static boolean allowNegativeBalance(Purpose purpose) {
            return purpose != USER && purpose != HOLD;
        }
    }

    public Account applyBalanceChange(List<Entry> entries) {
        var newBalance = balance;

        for (var entry : entries) {
            newBalance = applyBalanceDirection(entry.direction(), newBalance, entry.amount());
        }
        if (newBalance < 0 && !Purpose.allowNegativeBalance(purpose)) {
            throw new InsufficientFundsException(id, "Insufficient funds");
        }
        return new Account(id, purpose, assetCode, newBalance, normalBalance);
    }

    private long applyBalanceDirection(Direction direction, long balance, long entrySum) {
        if (direction == normalBalance) {
            return Math.addExact(balance, entrySum);
        }
        return Math.subtractExact(balance, entrySum);
    }
}
