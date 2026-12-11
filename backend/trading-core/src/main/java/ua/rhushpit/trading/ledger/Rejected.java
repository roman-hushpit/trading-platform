package ua.rhushpit.trading.ledger;

import java.util.UUID;
import ua.rhushpit.trading.ledger.model.RejectionReason;

public record Rejected(RejectionReason reason, UUID accountId) implements PostingResult {}
