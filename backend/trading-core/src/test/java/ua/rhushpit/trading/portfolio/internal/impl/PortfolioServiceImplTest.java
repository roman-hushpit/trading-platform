package ua.rhushpit.trading.portfolio.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.AssetBalanceSummary;
import ua.rhushpit.trading.ledger.model.AssetKind;
import ua.rhushpit.trading.portfolio.PortfolioPosition;
import ua.rhushpit.trading.portfolio.PortfolioView;
import ua.rhushpit.trading.shared.model.PlatformUser;

@ExtendWith(MockitoExtension.class)
class PortfolioServiceImplTest {

    private static final UUID USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Mock
    private AccountService accountService;

    @InjectMocks
    private PortfolioServiceImpl portfolioService;

    @Test
    void shouldMapUserBalancesToPortfolioPositions() {
        PlatformUser user = new PlatformUser(USER_ID);
        List<AssetBalanceSummary> balances = List.of(
                new AssetBalanceSummary("USD", AssetKind.CURRENCY, 2, 12_500L, 2_500L, 15_000L),
                new AssetBalanceSummary("AAPL", AssetKind.SECURITY, 0, 3L, 1L, 4L));
        when(accountService.getUserBalances(USER_ID)).thenReturn(balances);

        PortfolioView result = portfolioService.getPortfolio(user);

        assertThat(result)
                .isEqualTo(new PortfolioView(
                        USER_ID,
                        List.of(
                                new PortfolioPosition("USD", AssetKind.CURRENCY, 2, 12_500L, 2_500L, 15_000L),
                                new PortfolioPosition("AAPL", AssetKind.SECURITY, 0, 3L, 1L, 4L))));
        verify(accountService).getUserBalances(USER_ID);
    }

    @Test
    void shouldReturnPortfolioWithNoPositionsWhenUserHasNoBalances() {
        PlatformUser user = new PlatformUser(USER_ID);
        when(accountService.getUserBalances(USER_ID)).thenReturn(List.of());

        PortfolioView result = portfolioService.getPortfolio(user);

        assertThat(result).isEqualTo(new PortfolioView(USER_ID, List.of()));
        verify(accountService).getUserBalances(USER_ID);
    }
}
