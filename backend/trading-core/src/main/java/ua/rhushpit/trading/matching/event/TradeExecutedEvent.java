package ua.rhushpit.trading.matching.event;

import java.time.Instant;
import java.util.UUID;
import ua.rhushpit.trading.shared.model.Side;

public record TradeExecutedEvent(
        UUID tradeId,
        UUID takerOrderId,
        long fillNumber,
        String symbol,
        UUID buyOrderId,
        UUID sellOrderId,
        Side takerSide,
        long price,
        long quantity,
        Instant executedAt) {}
