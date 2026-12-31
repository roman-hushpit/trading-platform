package ua.rhushpit.trading.orders;

import java.util.UUID;
import ua.rhushpit.trading.shared.model.PlatformUser;

public interface OrderService {

    OrderResponse placeOrder(CreateOrderRequest order, PlatformUser user);

    CancellationResult cancelOrder(UUID orderId, PlatformUser user);

    OrderDetails getOrder(UUID orderId, PlatformUser user);

    OrderPage getOrders(PlatformUser user, UUID cursor, int limit);
}
