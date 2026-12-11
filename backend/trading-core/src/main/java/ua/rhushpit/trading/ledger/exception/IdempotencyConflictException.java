package ua.rhushpit.trading.ledger.exception;

public class IdempotencyConflictException extends LedgerException {
    public IdempotencyConflictException(String message) {
        super(message);
    }
}
