package ua.rhushpit.trading;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;
import ua.rhushpit.trading.common.BaseIT;

class TradingCoreApplicationTests extends BaseIT {

    @Autowired
    private RestTestClient restTestClient;

    @Test
    void actuatorHealthReturnsUp() {
        restTestClient
                .get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("UP");
    }
}
