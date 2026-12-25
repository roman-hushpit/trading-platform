package ua.rhushpit.trading.ledger.internal.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.ledger.AssetDetails;
import ua.rhushpit.trading.ledger.AssetService;
import ua.rhushpit.trading.ledger.exception.AssetNotFoundException;
import ua.rhushpit.trading.ledger.internal.data.entity.AssetEntity;
import ua.rhushpit.trading.ledger.internal.data.repository.AssetsRepository;
import ua.rhushpit.trading.ledger.model.AssetKind;

@Service
@RequiredArgsConstructor
public class AssetServiceImpl implements AssetService {
    private final AssetsRepository assetsRepository;

    @Override
    public AssetDetails getAssetDetails(String code) {
        AssetEntity asset =
                assetsRepository.findById(code).orElseThrow(() -> new AssetNotFoundException("Asset does not exist"));
        return new AssetDetails(asset.getCode(), asset.getIsin(), asset.getKind(), asset.getScale());
    }

    @Override
    public boolean isTradableAsset(String code) {
        return assetsRepository.existsByCodeAndKind(code, AssetKind.SECURITY);
    }
}
