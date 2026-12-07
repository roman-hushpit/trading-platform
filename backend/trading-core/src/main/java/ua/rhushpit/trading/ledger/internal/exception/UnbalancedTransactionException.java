package ua.rhushpit.trading.ledger.internal.exception;

public class UnbalancedTransactionException extends LedgerException {

    public UnbalancedTransactionException(String message) {
        super(message);
    }

    public UnbalancedTransactionException(String message, Throwable cause) {
        super(message, cause);
    }
}
