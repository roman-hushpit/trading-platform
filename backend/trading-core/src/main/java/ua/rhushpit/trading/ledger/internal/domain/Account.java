package ua.rhushpit.trading.ledger.internal.domain;

import java.util.UUID;
import lombok.Builder;
import lombok.NonNull;

@Builder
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
        USER
    }
}
