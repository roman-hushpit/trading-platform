package ua.rhushpit.trading.instruments.internal.it;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;
import ua.rhushpit.trading.common.BaseIT;

class InstrumentControllerIT extends BaseIT {

    @Autowired
    private RestTestClient restTestClient;

    @Test
    void shouldReturnSeededTradableInstruments() {
        restTestClient
                .get()
                .uri("/api/instruments")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .json("""
                        [
                          {"symbol":"AAPL","isin":"US0378331005","quantityScale":0,"quoteCurrency":"USD","priceScale":2},
                          {"symbol":"MSFT","isin":"US5949181045","quantityScale":0,"quoteCurrency":"USD","priceScale":2},
                          {"symbol":"NVDA","isin":"US67066G1040","quantityScale":0,"quoteCurrency":"USD","priceScale":2}
                        ]
                        """, JsonCompareMode.STRICT);
    }
}
