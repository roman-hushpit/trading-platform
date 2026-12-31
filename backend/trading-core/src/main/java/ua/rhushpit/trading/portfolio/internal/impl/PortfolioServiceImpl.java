package ua.rhushpit.trading.portfolio.internal.impl;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.AssetBalanceSummary;
import ua.rhushpit.trading.portfolio.PortfolioPosition;
import ua.rhushpit.trading.portfolio.PortfolioService;
import ua.rhushpit.trading.portfolio.PortfolioView;
import ua.rhushpit.trading.shared.model.PlatformUser;

@Service
@RequiredArgsConstructor
public class PortfolioServiceImpl implements PortfolioService {

    private final AccountService accountService;

    @Override
    public PortfolioView getPortfolio(PlatformUser user) {
        List<AssetBalanceSummary> balances = accountService.getUserBalances(user.id());
        List<PortfolioPosition> positions =
                balances.stream().map(this::toPosition).toList();
        return new PortfolioView(user.id(), positions);
    }

    private PortfolioPosition toPosition(AssetBalanceSummary summary) {
        return new PortfolioPosition(
                summary.assetCode(),
                summary.kind(),
                summary.scale(),
                summary.available(),
                summary.held(),
                summary.total());
    }
}
