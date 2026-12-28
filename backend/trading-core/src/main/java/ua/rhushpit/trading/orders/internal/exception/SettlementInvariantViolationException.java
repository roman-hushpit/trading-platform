package ua.rhushpit.trading.orders.internal.exception;

import java.util.UUID;
import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

public class SettlementInvariantViolationException extends DomainException {
    public SettlementInvariantViolationException(String message, UUID orderId, String reference) {
        super(
                ErrorCode.SETTLEMENT_INVARIANT_VIOLATION,
                String.format("%s; orderId: %s; reference: %s", message, orderId, reference));
    }

    public SettlementInvariantViolationException(String message, UUID orderId) {
        super(ErrorCode.SETTLEMENT_INVARIANT_VIOLATION, String.format("%s; orderId: %s", message, orderId));
    }
}
