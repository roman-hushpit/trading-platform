package ua.rhushpit.trading.matching.internal.data.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.matching.internal.data.entity.TradeEntity;

public interface TradeRepository extends JpaRepository<TradeEntity, UUID> {}
