package ua.rhushpit.trading.ledger.internal.data.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;

public interface EntryRepository extends Repository<EntryEntity, UUID> {

    Optional<EntryEntity> findById(UUID id);
}
