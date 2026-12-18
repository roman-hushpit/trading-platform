package ua.rhushpit.trading.matching.event;

import java.util.UUID;

public record OrderCancelledEvent(UUID orderId, String symbol, long remainingQuantity) {}
