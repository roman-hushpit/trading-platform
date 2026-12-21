package ua.rhushpit.trading.matching.internal.data.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.rhushpit.trading.matching.internal.data.entity.BookEntryEntity;

public interface BookEntryRepository extends JpaRepository<BookEntryEntity, UUID> {

    @Query(value = "SELECT nextval('matching.seq_book_entries_sequence')", nativeQuery = true)
    long nextBookSequence();
}
