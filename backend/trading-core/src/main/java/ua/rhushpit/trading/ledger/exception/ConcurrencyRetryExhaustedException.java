package ua.rhushpit.trading.ledger.exception;

import ua.rhushpit.trading.shared.exception.ErrorCode;

public class ConcurrencyRetryExhaustedException extends LedgerException {

    public ConcurrencyRetryExhaustedException(String message) {
        super(ErrorCode.CONCURRENCY_CONFLICT, message);
    }

    public ConcurrencyRetryExhaustedException(String message, Throwable cause) {
        super(ErrorCode.CONCURRENCY_CONFLICT, message, cause);
    }
}
