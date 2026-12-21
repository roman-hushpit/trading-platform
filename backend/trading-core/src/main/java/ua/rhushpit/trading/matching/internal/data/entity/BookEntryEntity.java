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
@Table(name = "book_entries", schema = "matching")
@Getter
@Setter
@NoArgsConstructor
public class BookEntryEntity extends BaseEntity {

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "symbol", nullable = false, updatable = false)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, updatable = false)
    private Side side;

    @Column(name = "limit_price", nullable = false, updatable = false)
    private long limitPrice;

    @Column(name = "remaining_quantity", nullable = false)
    private long remainingQuantity;

    @Column(name = "book_sequence", nullable = false, updatable = false)
    private long bookSequence;
}
