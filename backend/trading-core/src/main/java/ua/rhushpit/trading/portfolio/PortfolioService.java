package ua.rhushpit.trading.portfolio;

import ua.rhushpit.trading.shared.model.PlatformUser;

public interface PortfolioService {
    PortfolioView getPortfolio(PlatformUser user);
}
