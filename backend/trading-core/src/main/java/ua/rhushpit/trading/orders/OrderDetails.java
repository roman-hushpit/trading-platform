package ua.rhushpit.trading.orders;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

@Builder
public record OrderDetails(
        UUID id,
        String clientOrderId,
        UUID userId,
        OrderType type,
        TimeInForce timeInForce,
        OrderStatus status,
        String symbol,
        Side side,
        long limitPrice,
        long filledQuantity,
        long heldAmount,
        long consumedAmount,
        long quantity,
        Instant createdAt,
        Instant updatedAt) {}
