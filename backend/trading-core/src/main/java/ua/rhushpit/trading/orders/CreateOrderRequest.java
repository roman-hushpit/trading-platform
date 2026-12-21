package ua.rhushpit.trading.orders;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

public record CreateOrderRequest(
        @NotBlank @Size(max = 64) String clientOrderId,
        @NotBlank String symbol,
        @NotNull Side side,
        @NotNull OrderType orderType,
        @NotNull TimeInForce timeInForce,
        @Positive long quantity,
        @Positive long limitPrice) {}
