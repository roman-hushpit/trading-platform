package ua.rhushpit.trading.ledger.exception;

import java.util.UUID;
import lombok.Getter;

@Getter
public class InsufficientFundsException extends LedgerException {
    private final UUID accountId;

    public InsufficientFundsException(UUID accountId, String message) {
        super(message);
        this.accountId = accountId;
    }
}
