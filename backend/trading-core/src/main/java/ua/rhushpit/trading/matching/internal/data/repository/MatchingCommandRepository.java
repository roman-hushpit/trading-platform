package ua.rhushpit.trading.matching.internal.data.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.model.CommandType;

public interface MatchingCommandRepository extends JpaRepository<MatchingCommandEntity, Long> {

    @Query("SELECT DISTINCT symbol FROM MatchingCommandEntity WHERE processedAt IS NULL")
    List<String> findDistinctPendingSymbols();

    @Query(
            "SELECT m FROM MatchingCommandEntity m WHERE m.symbol = :symbol AND m.processedAt IS NULL ORDER BY m.sequence limit 1")
    Optional<MatchingCommandEntity> findPendingCommandBySymbol(@Param("symbol") String symbol);

    boolean existsByOrderIdAndType(UUID uuid, CommandType commandType);
}
