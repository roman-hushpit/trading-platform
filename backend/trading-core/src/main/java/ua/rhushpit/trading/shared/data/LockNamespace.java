package ua.rhushpit.trading.shared.data;

import lombok.Getter;

@Getter
public enum LockNamespace {
    TRANSACTION_POSTING(1),
    ORDER_CANCELLATION(2);
    private final int id;

    LockNamespace(int id) {
        this.id = id;
    }
}
