package ua.rhushpit.trading.orders.internal.exception;

import java.util.UUID;
import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class OrderNotFoundException extends DomainException {

    public OrderNotFoundException(UUID orderId) {
        super(ErrorCode.ORDER_NOT_FOUND, String.format("Order with id %s not found", orderId));
    }
}
