package ua.rhushpit.trading.ledger.exception;

import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class LedgerException extends DomainException {

    public LedgerException(String message) {
        super(ErrorCode.LEDGER_ERROR, message);
    }

    public LedgerException(String message, Throwable cause) {
        super(ErrorCode.LEDGER_ERROR, message, cause);
    }

    protected LedgerException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    protected LedgerException(ErrorCode errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }
}
