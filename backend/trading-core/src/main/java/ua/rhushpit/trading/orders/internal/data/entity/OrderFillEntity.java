package ua.rhushpit.trading.orders.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.rhushpit.trading.shared.data.BaseEntity;

@Entity
@Table(name = "order_fills", schema = "orders")
@Getter
@Setter
@NoArgsConstructor
public class OrderFillEntity extends BaseEntity {
    @Column(name = "trade_id", nullable = false)
    private UUID tradeId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "quantity", nullable = false)
    private Long quantity;

    @Column(name = "price", nullable = false)
    private Long price;

    @Column(name = "fee", nullable = false)
    private Long fee;

    @Column(name = "executed_at", nullable = false)
    private OffsetDateTime executedAt;
}
