package ua.rhushpit.trading.ledger;

import java.util.List;

public interface AssetService {

    AssetDetails getAssetDetails(String code);

    List<AssetDetails> getAllAssets();

    boolean isTradableAsset(String code);
}
