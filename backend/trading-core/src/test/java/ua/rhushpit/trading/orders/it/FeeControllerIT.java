package ua.rhushpit.trading.orders.it;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;
import ua.rhushpit.trading.common.BaseIT;

class FeeControllerIT extends BaseIT {

    @Autowired
    private RestTestClient restTestClient;

    /** Also proves that "fee" is not taken for an order id by GET /api/orders/{orderId}. */
    @Test
    void shouldReturnFeePerTrade() {
        restTestClient
                .get()
                .uri("/api/orders/fee")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .json("""
                        {"feePerTrade":100}
                        """, JsonCompareMode.STRICT);
    }
}
