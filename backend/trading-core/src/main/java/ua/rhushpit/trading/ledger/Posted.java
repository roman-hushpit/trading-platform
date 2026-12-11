package ua.rhushpit.trading.ledger;

import java.util.UUID;

public record Posted(UUID transactionId, boolean replayed) implements PostingResult {}
