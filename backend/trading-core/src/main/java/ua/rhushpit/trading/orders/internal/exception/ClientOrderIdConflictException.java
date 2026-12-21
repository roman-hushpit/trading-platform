package ua.rhushpit.trading.orders.internal.exception;

import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class ClientOrderIdConflictException extends DomainException {

    public ClientOrderIdConflictException(String message) {
        super(ErrorCode.IDEMPOTENCY_CONFLICT, message);
    }
}
