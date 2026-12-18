package ua.rhushpit.trading.orders;

import java.util.Optional;
import java.util.UUID;
import ua.rhushpit.trading.shared.model.PlatformUser;

public interface OrderService {

    OrderResponse placeOrder(CreateOrderRequest order, PlatformUser user);

    CancellationResult cancelOrder(UUID orderId, PlatformUser user);

    Optional<OrderDetails> getOrder(UUID orderId, PlatformUser user);
}
