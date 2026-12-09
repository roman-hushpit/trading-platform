package ua.rhushpit.trading.ledger.internal.data.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;

public interface AccountRepository extends JpaRepository<AccountEntity, UUID> {}
