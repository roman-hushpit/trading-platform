package ua.rhushpit.trading.orders;

import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

public record CreateOrderRequest(
        String clientOrderId,
        String symbol,
        Side side,
        OrderType orderType,
        TimeInForce timeInForce,
        long quantity,
        long limitPrice) {}
