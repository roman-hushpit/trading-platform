package ua.rhushpit.trading.ledger.internal.data.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.model.AccountPurpose;

public interface AccountRepository extends JpaRepository<AccountEntity, UUID> {

    List<AccountEntity> findAllByIdInOrderByIdAsc(Collection<UUID> ids);

    Optional<AccountEntity> findByOwnerIdAndAssetCodeAndPurpose(UUID userId, String assetCode, AccountPurpose purpose);

    @Modifying
    @Query(value = """
        INSERT INTO ledger.accounts (id, owner_id, purpose, asset_code, normal_balance)
        VALUES (:id, :ownerId, :purpose, :assetCode, :normalBalance)
        ON CONFLICT (owner_id, purpose, asset_code) DO NOTHING
        """, nativeQuery = true)
    int insertIgnoreConflict(
            @Param("id") UUID id,
            @Param("ownerId") UUID ownerId,
            @Param("purpose") String purpose,
            @Param("assetCode") String assetCode,
            @Param("normalBalance") String normalBalance);
}
