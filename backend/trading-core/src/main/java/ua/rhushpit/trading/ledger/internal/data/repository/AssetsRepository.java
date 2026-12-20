package ua.rhushpit.trading.ledger.internal.data.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.ledger.internal.data.entity.AssetEntity;

public interface AssetsRepository extends JpaRepository<AssetEntity, String> {}
