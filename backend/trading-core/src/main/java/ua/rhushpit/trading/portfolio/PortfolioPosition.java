package ua.rhushpit.trading.portfolio;

import ua.rhushpit.trading.ledger.model.AssetKind;

public record PortfolioPosition(String assetCode, AssetKind kind, int scale, long available, long held, long total) {}
