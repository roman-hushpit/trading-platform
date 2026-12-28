package ua.rhushpit.trading.orders.internal.data.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.internal.exception.SettlementInvariantViolationException;
import ua.rhushpit.trading.shared.model.Side;

class OrderEntityTest {

    @Test
    void shouldOpenAcceptedOrderAndKeepPartiallyFilledOrderPartiallyFilled() {
        OrderEntity acceptedOrder = order(OrderStatus.ACCEPTED, Side.BUY, 10L, 151_000L);

        acceptedOrder.markOpen();

        assertThat(acceptedOrder.getStatus()).isEqualTo(OrderStatus.OPEN);

        OrderEntity partiallyFilledOrder = order(OrderStatus.ACCEPTED, Side.BUY, 10L, 151_000L);
        partiallyFilledOrder.recordExecution(4L, 15_000L, 100L);
        partiallyFilledOrder.markOpen();

        assertThat(partiallyFilledOrder.getStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
    }

    @Test
    void shouldAccumulateBuyExecutionAmountAndFillStatus() {
        OrderEntity order = order(OrderStatus.ACCEPTED, Side.BUY, 10L, 151_000L);

        order.recordExecution(4L, 15_000L, 100L);
        order.recordExecution(6L, 14_900L, 100L);

        assertThat(order.getFilledQuantity()).isEqualTo(10L);
        assertThat(order.getConsumedAmount()).isEqualTo(149_600L);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void shouldAccountForSellExecutionInShares() {
        OrderEntity order = order(OrderStatus.OPEN, Side.SELL, 10L, 10L);

        order.recordExecution(4L, 15_000L, 0L);

        assertThat(order.getFilledQuantity()).isEqualTo(4L);
        assertThat(order.getConsumedAmount()).isEqualTo(4L);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
    }

    @Test
    void shouldCancelLiveOrderAndRejectExecutionAfterward() {
        OrderEntity order = order(OrderStatus.ACCEPTED, Side.BUY, 10L, 151_000L);

        order.markCancelled();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThatThrownBy(() -> order.recordExecution(1L, 15_000L, 100L))
                .isInstanceOf(SettlementInvariantViolationException.class);
        assertThat(order.getFilledQuantity()).isZero();
        assertThat(order.getConsumedAmount()).isZero();
    }

    @Test
    void shouldRejectExecutionThatWouldOverfillOrExceedTheHoldWithoutChangingOrder() {
        OrderEntity overfilledOrder = order(OrderStatus.ACCEPTED, Side.BUY, 5L, 75_500L);
        overfilledOrder.recordExecution(4L, 15_000L, 100L);

        assertThatThrownBy(() -> overfilledOrder.recordExecution(2L, 15_000L, 100L))
                .isInstanceOf(SettlementInvariantViolationException.class);
        assertThat(overfilledOrder.getFilledQuantity()).isEqualTo(4L);
        assertThat(overfilledOrder.getConsumedAmount()).isEqualTo(60_100L);
        assertThat(overfilledOrder.getStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        OrderEntity insufficientHoldOrder = order(OrderStatus.ACCEPTED, Side.BUY, 2L, 10L);
        assertThatThrownBy(() -> insufficientHoldOrder.recordExecution(1L, 15_000L, 100L))
                .isInstanceOf(SettlementInvariantViolationException.class);
        assertThat(insufficientHoldOrder.getFilledQuantity()).isZero();
        assertThat(insufficientHoldOrder.getConsumedAmount()).isZero();
        assertThat(insufficientHoldOrder.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void shouldRejectInvalidExecutionValues() {
        OrderEntity order = order(OrderStatus.ACCEPTED, Side.BUY, 10L, 151_000L);

        assertThatThrownBy(() -> order.recordExecution(0L, 15_000L, 100L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> order.recordExecution(1L, 0L, 100L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> order.recordExecution(1L, 15_000L, -1L)).isInstanceOf(IllegalArgumentException.class);

        assertThat(order.getFilledQuantity()).isZero();
        assertThat(order.getConsumedAmount()).isZero();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void shouldNotAllowTransitionsOutOfTerminalStates() {
        OrderEntity filledOrder = order(OrderStatus.ACCEPTED, Side.BUY, 1L, 15_100L);
        filledOrder.recordExecution(1L, 15_000L, 100L);
        OrderEntity cancelledOrder = order(OrderStatus.ACCEPTED, Side.BUY, 1L, 15_100L);
        cancelledOrder.markCancelled();
        OrderEntity rejectedOrder = order(OrderStatus.REJECTED, Side.BUY, 1L, 0L);

        assertThatThrownBy(filledOrder::markOpen).isInstanceOf(SettlementInvariantViolationException.class);
        assertThatThrownBy(filledOrder::markCancelled).isInstanceOf(SettlementInvariantViolationException.class);
        assertThatThrownBy(cancelledOrder::markOpen).isInstanceOf(SettlementInvariantViolationException.class);
        assertThatThrownBy(rejectedOrder::markCancelled).isInstanceOf(SettlementInvariantViolationException.class);
        assertThatThrownBy(() -> rejectedOrder.recordExecution(1L, 15_000L, 0L))
                .isInstanceOf(SettlementInvariantViolationException.class);
    }

    @Test
    void shouldRejectNonInitialStatusInConstructor() {
        assertThatThrownBy(() -> new OrderEntity(UUID.randomUUID(), OrderStatus.OPEN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private OrderEntity order(OrderStatus status, Side side, long quantity, long heldAmount) {
        OrderEntity order = new OrderEntity(
                UUID.randomUUID(), status == OrderStatus.REJECTED ? OrderStatus.REJECTED : OrderStatus.ACCEPTED);
        order.setSide(side);
        order.setQuantity(quantity);
        order.setHeldAmount(heldAmount);
        if (status == OrderStatus.OPEN) {
            order.markOpen();
        }
        return order;
    }
}
