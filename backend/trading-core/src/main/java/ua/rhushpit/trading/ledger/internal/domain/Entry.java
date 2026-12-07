package ua.rhushpit.trading.ledger.internal.domain;

import lombok.Builder;
import lombok.NonNull;

@Builder
public record Entry(
        @NonNull Account account,
        @NonNull Type type,
        @NonNull Direction direction,
        long amount) {

    public enum Type {
        TRADE_PAYMENT,
        TRADE_PROCEEDS,
        FEE,
        SHARES_DELIVERY,
        HOLD,
        HOLD_RELEASE,
        DEPOSIT
    }
}
