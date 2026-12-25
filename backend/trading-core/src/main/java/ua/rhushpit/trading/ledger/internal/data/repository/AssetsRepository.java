package ua.rhushpit.trading.ledger.internal.data.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.ledger.internal.data.entity.AssetEntity;
import ua.rhushpit.trading.ledger.model.AssetKind;

public interface AssetsRepository extends JpaRepository<AssetEntity, String> {

    boolean existsByCodeAndKind(String code, AssetKind kind);
}
