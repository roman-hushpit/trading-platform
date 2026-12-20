package ua.rhushpit.trading.ledger.model;

import lombok.Getter;

@Getter
public enum AccountPurpose {
    TREASURY(Direction.DEBIT, true, false),
    FEES(Direction.CREDIT, true, false),
    HOLD(Direction.CREDIT, false, true),
    USER(Direction.CREDIT, false, true);
    private final Direction normalBalance;
    private final boolean negativeBalanceAllowed;
    private final boolean userOwned;

    AccountPurpose(Direction normalBalance, boolean negativeBalanceAllowed, boolean userOwned) {
        this.normalBalance = normalBalance;
        this.negativeBalanceAllowed = negativeBalanceAllowed;
        this.userOwned = userOwned;
    }
}
