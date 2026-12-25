package ua.rhushpit.trading.ledger;

import ua.rhushpit.trading.ledger.model.AssetKind;

public record AssetDetails(String code, String isin, AssetKind kind, Integer scale) {}
