package ua.rhushpit.trading.orders.internal.api;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.shared.model.PlatformUser;

@RequiredArgsConstructor
@RestController
public class OrderController {

    public static final UUID DUMMY_USER = UUID.randomUUID();
    private final OrderService orderService;

    @PostMapping("/orders")
    public ResponseEntity<OrderDetails> placeOrder(@Valid @RequestBody CreateOrderRequest request) {
        PlatformUser user = new PlatformUser(DUMMY_USER);

        var orderResponse = orderService.placeOrder(request, user);
        return orderResponse.created()
                ? ResponseEntity.status(HttpStatus.CREATED).body(orderResponse.order())
                : ResponseEntity.ok(orderResponse.order());
    }
}
