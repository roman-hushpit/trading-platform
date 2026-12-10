package ua.rhushpit.trading.ledger.exception;

public class UnbalancedTransactionException extends LedgerException {

    public UnbalancedTransactionException(String message) {
        super(message);
    }
}
