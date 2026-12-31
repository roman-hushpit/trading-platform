package ua.rhushpit.trading.portfolio;

import java.util.List;
import java.util.UUID;

public record PortfolioView(UUID userId, List<PortfolioPosition> positions) {}
