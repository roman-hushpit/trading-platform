package ua.rhushpit.trading.matching.internal.data.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.matching.internal.data.entity.TradeEntity;

public interface TradeRepository extends JpaRepository<TradeEntity, UUID> {
    @Query("SELECT COALESCE(MAX(t.fillNo), 0) + 1 FROM TradeEntity t WHERE t.takerOrderId = :takerOrderId")
    long nextFillNo(@Param("takerOrderId") UUID takerOrderId);

    @Query("SELECT COALESCE(SUM(t.quantity), 0) FROM TradeEntity t WHERE t.takerOrderId = :takerOrderId")
    long sumFilledQuantity(@Param("takerOrderId") UUID takerOrderId);
}
