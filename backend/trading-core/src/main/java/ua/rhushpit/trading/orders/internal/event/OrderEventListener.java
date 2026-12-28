package ua.rhushpit.trading.orders.internal.event;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.matching.event.OrderCancelledEvent;
import ua.rhushpit.trading.matching.event.OrderRestedEvent;
import ua.rhushpit.trading.matching.event.TradeExecutedEvent;

@Service
@RequiredArgsConstructor
public class OrderEventListener {

    private final EventHandlerService handler;

    @EventListener
    void on(TradeExecutedEvent event) {
        handler.handleTradeExecuted(event);
    }

    @EventListener
    void on(OrderRestedEvent event) {
        handler.handleOrderRested(event);
    }

    @EventListener
    void on(OrderCancelledEvent event) {
        handler.handleOrderCancelled(event);
    }
}
