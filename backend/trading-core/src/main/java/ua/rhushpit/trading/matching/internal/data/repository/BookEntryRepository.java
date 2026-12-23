package ua.rhushpit.trading.matching.internal.data.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.matching.internal.data.entity.BookEntryEntity;

public interface BookEntryRepository extends JpaRepository<BookEntryEntity, UUID> {

    @Query(value = "SELECT nextval('matching.seq_book_entries_sequence')", nativeQuery = true)
    long nextBookSequence();

    /**
     * For an incoming BUY order: finds crossing resting SELL orders (asks)
     * ordered by lowest price first, then earliest bookSequence (FIFO).
     */
    @Query("""
            SELECT b FROM BookEntryEntity b
            WHERE b.symbol = :symbol
              AND b.side = ua.rhushpit.trading.shared.model.Side.SELL
              AND b.limitPrice <= :maxBuyPrice
            ORDER BY b.limitPrice ASC, b.bookSequence ASC
            """)
    List<BookEntryEntity> findCrossingSells(
            @Param("symbol") String symbol, @Param("maxBuyPrice") long maxBuyPrice, Pageable pageable);

    /**
     * For an incoming SELL order: finds crossing resting BUY orders (bids)
     * ordered by highest price first, then earliest bookSequence (FIFO).
     */
    @Query("""
            SELECT b FROM BookEntryEntity b
            WHERE b.symbol = :symbol
              AND b.side = ua.rhushpit.trading.shared.model.Side.BUY
              AND b.limitPrice >= :minSellPrice
            ORDER BY b.limitPrice DESC, b.bookSequence ASC
            """)
    List<BookEntryEntity> findCrossingBuys(
            @Param("symbol") String symbol, @Param("minSellPrice") long minSellPrice, Pageable pageable);

    Optional<BookEntryEntity> findByOrderId(UUID orderId);
}
