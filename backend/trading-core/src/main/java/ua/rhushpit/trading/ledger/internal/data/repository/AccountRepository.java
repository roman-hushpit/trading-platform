package ua.rhushpit.trading.ledger.internal.data.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.rhushpit.trading.ledger.AssetBalanceSummary;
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

    @Query("""
        SELECT new  ua.rhushpit.trading.ledger.AssetBalanceSummary(
            a.assetCode,
            ast.kind,
            ast.scale,
            COALESCE(SUM(CASE WHEN a.purpose = ua.rhushpit.trading.ledger.model.AccountPurpose.USER THEN a.balance ELSE 0L END), 0L),
            COALESCE(SUM(CASE WHEN a.purpose = ua.rhushpit.trading.ledger.model.AccountPurpose.HOLD THEN a.balance ELSE 0L END), 0L),
            COALESCE(SUM(a.balance), 0L)
        )
        FROM AccountEntity a
        JOIN AssetEntity ast ON ast.code = a.assetCode
        WHERE a.ownerId = :userId
          AND a.purpose IN (
              ua.rhushpit.trading.ledger.model.AccountPurpose.USER,
              ua.rhushpit.trading.ledger.model.AccountPurpose.HOLD
          )
        GROUP BY a.assetCode, ast.kind, ast.scale
        ORDER BY ast.kind ASC, a.assetCode ASC
        """)
    List<AssetBalanceSummary> findUserBalanceSummaries(@Param("userId") UUID userId);
}
