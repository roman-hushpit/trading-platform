package ua.rhushpit.trading.ledger;

import ua.rhushpit.trading.ledger.model.AssetKind;

public record AssetBalanceSummary(String assetCode, AssetKind kind, int scale, long available, long held, long total) {}
