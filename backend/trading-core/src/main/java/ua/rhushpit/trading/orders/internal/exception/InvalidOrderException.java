package ua.rhushpit.trading.orders.internal.exception;

import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class InvalidOrderException extends DomainException {

    public InvalidOrderException(String message) {
        super(ErrorCode.INVALID_ORDER, message);
    }
}
