package ua.rhushpit.trading.ledger.exception;

public class ConcurrencyRetryExhaustedException extends LedgerException {

    public ConcurrencyRetryExhaustedException(String message, Throwable cause) {
        super(message, cause);
    }
}
