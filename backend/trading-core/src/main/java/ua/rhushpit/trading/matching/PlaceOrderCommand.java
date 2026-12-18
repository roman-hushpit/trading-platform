package ua.rhushpit.trading.matching;

import java.util.UUID;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

public record PlaceOrderCommand(
        UUID orderId, UUID userId, String symbol, TimeInForce timeInForce, Side side, long limitPrice, long quantity) {}
