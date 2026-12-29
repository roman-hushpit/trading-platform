package ua.rhushpit.trading.orders.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.orders.internal.exception.SettlementInvariantViolationException;
import ua.rhushpit.trading.shared.data.BaseEntity;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

@Entity
@Table(name = "orders", schema = "orders")
@Getter
@Setter
@NoArgsConstructor
public class OrderEntity extends BaseEntity {
    public OrderEntity(UUID orderId) {
        this(orderId, OrderStatus.ACCEPTED);
    }

    public OrderEntity(UUID orderId, OrderStatus status) {
        super(orderId);
        if (status != OrderStatus.ACCEPTED && status != OrderStatus.REJECTED) {
            throw new IllegalArgumentException("An order must be created as ACCEPTED or REJECTED");
        }
        this.status = status;
    }

    @Column(name = "client_order_id", nullable = false, updatable = false)
    private String clientOrderId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private OrderType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_in_force", nullable = false, updatable = false)
    private TimeInForce timeInForce;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Setter(AccessLevel.NONE)
    private OrderStatus status;

    @Column(name = "symbol", nullable = false, updatable = false)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, updatable = false)
    private Side side;

    @Column(name = "limit_price", nullable = false, updatable = false)
    private long limitPrice;

    @Column(name = "quantity", nullable = false, updatable = false)
    private long quantity;

    @Column(name = "filled_quantity", nullable = false)
    @Setter(AccessLevel.NONE)
    private long filledQuantity;

    @Column(name = "held_amount", nullable = false)
    private long heldAmount;

    @Column(name = "consumed_amount", nullable = false)
    @Setter(AccessLevel.NONE)
    private long consumedAmount;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public void markOpen() {
        if (status == null) {
            throw invalidTransition("OPEN");
        }
        switch (status) {
            case ACCEPTED -> status = OrderStatus.OPEN;
            case OPEN, PARTIALLY_FILLED -> {
                // The order may have been opened already or filled before it rested.
            }
            case FILLED, CANCELLED, REJECTED -> throw invalidTransition("OPEN");
            default -> throw invalidTransition("OPEN");
        }
    }

    public void markCancelled() {
        requireLive("CANCELLED");
        status = OrderStatus.CANCELLED;
    }

    public void recordExecution(long executionQuantity, long executionPrice, long fee) {
        requireLive("record an execution");
        if (executionQuantity <= 0) {
            throw new IllegalArgumentException("Execution quantity must be greater than zero");
        }
        if (executionPrice <= 0) {
            throw new IllegalArgumentException("Execution price must be greater than zero");
        }
        if (fee < 0) {
            throw new IllegalArgumentException("Execution fee must not be negative");
        }

        long newFilledQuantity = Math.addExact(filledQuantity, executionQuantity);
        if (newFilledQuantity > quantity) {
            throw new SettlementInvariantViolationException(
                    "Execution quantity exceeds the order quantity", this.getId());
        }

        long executionAmount = side == Side.BUY
                ? Math.addExact(Math.multiplyExact(executionQuantity, executionPrice), fee)
                : executionQuantity;
        long newConsumedAmount = Math.addExact(consumedAmount, executionAmount);
        if (newConsumedAmount > heldAmount) {
            throw new SettlementInvariantViolationException("Consumed amount exceeds the held amount", this.getId());
        }

        filledQuantity = newFilledQuantity;
        consumedAmount = newConsumedAmount;
        status = newFilledQuantity == quantity ? OrderStatus.FILLED : OrderStatus.PARTIALLY_FILLED;
    }

    public boolean isLive() {
        return status == OrderStatus.ACCEPTED || status == OrderStatus.OPEN || status == OrderStatus.PARTIALLY_FILLED;
    }

    private void requireLive(String operation) {
        if (!isLive()) {
            throw invalidTransition(operation);
        }
    }

    private SettlementInvariantViolationException invalidTransition(String operation) {
        return new SettlementInvariantViolationException(
                "Cannot " + operation + " an order in " + status + " state", this.getId());
    }
}
