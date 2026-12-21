package ua.rhushpit.trading.matching.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

@Entity
@Table(name = "matching_commands", schema = "matching")
@Getter
@Setter
@NoArgsConstructor
public class MatchingCommandEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sequence", updatable = false)
    private Long sequence;

    @Column(name = "symbol", nullable = false, updatable = false)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private CommandType type;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_in_force", updatable = false)
    private TimeInForce timeInForce;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", updatable = false)
    private Side side;

    @Column(name = "limit_price", updatable = false)
    private Long limitPrice;

    @Column(name = "quantity", updatable = false)
    private Long quantity;

    @Column(name = "processed_at")
    private OffsetDateTime processedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    @Generated
    private OffsetDateTime createdAt;
}
