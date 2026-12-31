package ua.rhushpit.trading.portfolio.internal.api;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.rhushpit.trading.portfolio.PortfolioService;
import ua.rhushpit.trading.portfolio.PortfolioView;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.web.CurrentUserProvider;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/portfolio")
public class PortfolioController {
    private final CurrentUserProvider userProvider;
    private final PortfolioService portfolioService;

    @GetMapping
    public PortfolioView getPortfolio() {
        PlatformUser user = userProvider.getCurrentUser();
        return portfolioService.getPortfolio(user);
    }
}
