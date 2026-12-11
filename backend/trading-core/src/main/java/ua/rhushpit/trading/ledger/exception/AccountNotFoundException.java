package ua.rhushpit.trading.ledger.exception;

public class AccountNotFoundException extends LedgerException {

    public AccountNotFoundException(String message) {
        super(message);
    }
}
