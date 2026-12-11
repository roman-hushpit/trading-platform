package ua.rhushpit.trading.ledger.model;

public enum AccountPurpose {
    TREASURY,
    FEES,
    HOLD,
    USER;

    public static boolean allowNegativeBalance(AccountPurpose purpose) {
        return purpose != USER && purpose != HOLD;
    }
}
