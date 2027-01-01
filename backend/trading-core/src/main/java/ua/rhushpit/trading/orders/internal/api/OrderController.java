package ua.rhushpit.trading.orders.internal.api;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ua.rhushpit.trading.orders.CancellationResult;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderPage;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.internal.exception.OrderNotCancellableException;
import ua.rhushpit.trading.orders.internal.exception.OrderNotFoundException;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.web.CurrentUserProvider;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final CurrentUserProvider currentUserProvider;

    @PostMapping
    public ResponseEntity<OrderDetails> placeOrder(@Valid @RequestBody CreateOrderRequest request) {
        PlatformUser currentUser = currentUserProvider.getCurrentUser();
        var orderResponse = orderService.placeOrder(request, currentUser);
        return orderResponse.created()
                ? ResponseEntity.status(HttpStatus.CREATED).body(orderResponse.order())
                : ResponseEntity.ok(orderResponse.order());
    }

    @GetMapping("/{orderId}")
    public OrderDetails getOrder(@PathVariable UUID orderId) {
        PlatformUser currentUser = currentUserProvider.getCurrentUser();
        return orderService.getOrder(orderId, currentUser);
    }

    @DeleteMapping("/{orderId}")
    public ResponseEntity<Void> cancelOrder(@PathVariable UUID orderId) {
        PlatformUser currentUser = currentUserProvider.getCurrentUser();
        CancellationResult result = orderService.cancelOrder(orderId, currentUser);
        return switch (result) {
            case CancellationResult.Accepted _ -> ResponseEntity.accepted().build();
            case CancellationResult.NotCancellable notCancellable ->
                switch (notCancellable.reason()) {
                    case ALREADY_CANCELLED -> ResponseEntity.noContent().build();
                    case ALREADY_FILLED -> throw new OrderNotCancellableException("Order is already filled");
                    case REJECTED -> throw new OrderNotCancellableException("Order is rejected");
                };
            case CancellationResult.NotFound _ -> throw new OrderNotFoundException(orderId);
        };
    }

    @GetMapping
    public OrderPage getOrders(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) List<OrderStatus> statuses) {
        int safeLimit = Math.clamp(limit, 1, 100);
        PlatformUser currentUser = currentUserProvider.getCurrentUser();
        return orderService.getOrders(currentUser, statuses, cursor, safeLimit);
    }
}
