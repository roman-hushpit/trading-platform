package ua.rhushpit.trading.portfolio.internal.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.common.TradingTestSupport;
import ua.rhushpit.trading.ledger.model.AssetKind;
import ua.rhushpit.trading.portfolio.PortfolioPosition;
import ua.rhushpit.trading.portfolio.PortfolioView;
import ua.rhushpit.trading.shared.model.PlatformUser;

public class PortfolioControllerIT extends BaseIT {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired
    private TradingTestSupport trading;

    @Autowired
    private RestTestClient restTestClient;

    @Test
    void shouldReturnCurrentUsersPortfolioDetails() {
        PlatformUser user = new PlatformUser(USER_ID);
        trading.deposit(user, "USD", 12_500L);
        trading.deposit(user, "AAPL", 3L);

        PortfolioView response = restTestClient
                .get()
                .uri("/api/portfolio")
                .header("X-USER-ID", USER_ID.toString())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(PortfolioView.class)
                .returnResult()
                .getResponseBody();

        assertThat(response)
                .isEqualTo(new PortfolioView(
                        USER_ID,
                        List.of(
                                new PortfolioPosition("USD", AssetKind.CURRENCY, 2, 12_500L, 0L, 12_500L),
                                new PortfolioPosition("AAPL", AssetKind.SECURITY, 0, 3L, 0L, 3L))));
    }

    @Test
    void shouldReturnCurrentUsersPortfolioWithHeldAmountWhenOpenOrder() {
        PlatformUser user = new PlatformUser(USER_ID);
        trading.deposit(user, "USD", 12_500L);
        trading.deposit(user, "AAPL", 3L);

        trading.buyGtc(user, "AAPL", 1, 400L);
        trading.awaitMatching("AAPL");

        PortfolioView response = restTestClient
                .get()
                .uri("/api/portfolio")
                .header("X-USER-ID", USER_ID.toString())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(PortfolioView.class)
                .returnResult()
                .getResponseBody();

        assertThat(response)
                .isEqualTo(new PortfolioView(
                        USER_ID,
                        List.of(
                                new PortfolioPosition("USD", AssetKind.CURRENCY, 2, 12_000L, 500L, 12_500L),
                                new PortfolioPosition("AAPL", AssetKind.SECURITY, 0, 3L, 0L, 3L))));
    }
}
