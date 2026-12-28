package ua.rhushpit.trading.orders.internal.data.repository;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.orders.internal.data.entity.OrderFillEntity;

public interface OrderFillRepository extends JpaRepository<OrderFillEntity, UUID> {

    @Modifying
    @Query(value = """
                    INSERT INTO orders.order_fills(id, trade_id, order_id, quantity, price, fee, executed_at)
                    VALUES (:id, :tradeId, :orderId, :quantity, :price, :fee, :executedAt)
                    ON CONFLICT (trade_id, order_id) DO NOTHING
                    """, nativeQuery = true)
    int insertIgnoreConflict(
            @Param("id") UUID id,
            @Param("tradeId") UUID tradeId,
            @Param("orderId") UUID orderId,
            @Param("quantity") Long quantity,
            @Param("price") Long price,
            @Param("fee") Long fee,
            @Param("executedAt") Instant executedAt);
}
