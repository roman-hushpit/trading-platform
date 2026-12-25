package ua.rhushpit.trading.ledger;

public interface AssetService {

    AssetDetails getAssetDetails(String code);

    boolean isTradableAsset(String code);
}
