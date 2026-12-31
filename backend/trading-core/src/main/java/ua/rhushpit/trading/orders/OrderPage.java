package ua.rhushpit.trading.orders;

import java.util.List;
import java.util.UUID;

public record OrderPage(List<OrderDetails> items, UUID nextCursor, boolean hasMore) {}
