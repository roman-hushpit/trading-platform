package ua.rhushpit.trading.matching.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.rhushpit.trading.shared.data.BaseEntity;
import ua.rhushpit.trading.shared.model.Side;

@Entity
@Table(name = "trades", schema = "matching")
@Getter
@Setter
@NoArgsConstructor
public class TradeEntity extends BaseEntity {

    @Column(name = "symbol", nullable = false, updatable = false)
    private String symbol;

    @Column(name = "taker_order_id", nullable = false, updatable = false)
    private UUID takerOrderId;

    @Column(name = "fill_no", nullable = false, updatable = false)
    private long fillNo;

    @Column(name = "maker_order_id", nullable = false, updatable = false)
    private UUID makerOrderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "taker_side", nullable = false, updatable = false)
    private Side takerSide;

    @Column(name = "buyer_user_id", nullable = false, updatable = false)
    private UUID buyerUserId;

    @Column(name = "seller_user_id", nullable = false, updatable = false)
    private UUID sellerUserId;

    @Column(name = "price", nullable = false, updatable = false)
    private long price;

    @Column(name = "quantity", nullable = false, updatable = false)
    private long quantity;
}
