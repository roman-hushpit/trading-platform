package ua.rhushpit.trading.orders.internal.exception;

import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class OrderNotCancellableException extends DomainException {

    public OrderNotCancellableException(String message) {
        super(ErrorCode.NON_CANCELABLE_ORDER, message);
    }
}
