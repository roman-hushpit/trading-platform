package ua.rhushpit.trading.orders;

public record OrderResponse(OrderDetails order, boolean created) {}
