package ua.rhushpit.trading.portfolio.internal.api;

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
import ua.rhushpit.trading.ledger.model.AssetKind;
import ua.rhushpit.trading.portfolio.PortfolioPosition;
import ua.rhushpit.trading.portfolio.PortfolioService;
import ua.rhushpit.trading.portfolio.PortfolioView;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.web.CurrentUserProvider;

@ExtendWith(MockitoExtension.class)
class PortfolioControllerTest {

    private static final UUID USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Mock
    private CurrentUserProvider userProvider;

    @Mock
    private PortfolioService portfolioService;

    @InjectMocks
    private PortfolioController controller;

    @Test
    void shouldReturnPortfolioForCurrentUser() {
        PlatformUser user = new PlatformUser(USER_ID);
        PortfolioView portfolio = new PortfolioView(
                USER_ID, List.of(new PortfolioPosition("USD", AssetKind.CURRENCY, 2, 100L, 0L, 100L)));
        when(userProvider.getCurrentUser()).thenReturn(user);
        when(portfolioService.getPortfolio(user)).thenReturn(portfolio);

        PortfolioView result = controller.getPortfolio();

        assertThat(result).isSameAs(portfolio);
        verify(userProvider).getCurrentUser();
        verify(portfolioService).getPortfolio(user);
    }
}
