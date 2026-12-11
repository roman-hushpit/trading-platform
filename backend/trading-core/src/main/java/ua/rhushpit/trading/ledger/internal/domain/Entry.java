package ua.rhushpit.trading.ledger.internal.domain;

import lombok.Builder;
import lombok.NonNull;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;

@Builder
public record Entry(
        @NonNull Account account,
        @NonNull EntryType type,
        @NonNull Direction direction,
        long amount) {}
