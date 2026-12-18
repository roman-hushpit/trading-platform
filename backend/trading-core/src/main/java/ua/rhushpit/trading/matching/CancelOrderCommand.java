package ua.rhushpit.trading.matching;

import java.util.UUID;

public record CancelOrderCommand(UUID orderId, UUID userId, String symbol) {}
