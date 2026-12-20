package ua.rhushpit.trading.common;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import ua.rhushpit.trading.TestcontainersConfiguration;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
public abstract class BaseIT {
    static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE ledger.entries, ledger.transactions");
        jdbcTemplate.update("DELETE FROM ledger.accounts WHERE owner_id <> ?", SYSTEM_OWNER_ID);
        jdbcTemplate.execute("UPDATE ledger.accounts SET balance = 0, version = 0");
    }
}
