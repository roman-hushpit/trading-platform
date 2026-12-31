package ua.rhushpit.trading.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import ua.rhushpit.trading.TestcontainersConfiguration;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, TradingTestSupport.class})
@ActiveProfiles("test")
public abstract class BaseIT {
    // Системні акаунти з V2 seed
    protected static final UUID TREASURY_USD = UUID.fromString("10000000-0000-0000-0000-000000000001");
    protected static final UUID FEES_USD = UUID.fromString("10000000-0000-0000-0000-000000000002");
    protected static final UUID TREASURY_AAPL = UUID.fromString("10000000-0000-0000-0000-000000000003");
    protected static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("DELETE FROM event_publication");

        jdbcTemplate.execute("DELETE FROM matching.matching_commands");
        jdbcTemplate.execute("DELETE FROM matching.trades");
        jdbcTemplate.execute("DELETE FROM matching.book_entries");

        jdbcTemplate.execute("DELETE FROM orders.order_fills");
        jdbcTemplate.execute("DELETE FROM orders.orders");

        jdbcTemplate.execute("TRUNCATE ledger.entries, ledger.transactions");
        jdbcTemplate.update("DELETE FROM ledger.accounts WHERE owner_id <> ?", SYSTEM_OWNER_ID);
        jdbcTemplate.execute("UPDATE ledger.accounts SET balance = 0, version = 0");
    }

    /**
     * Інваріант з ADR: кешований баланс кожного акаунта == сума його entries за правилом проведення.
     */
    protected void assertLedgerReconciles() {
        List<String> mismatches = jdbcTemplate.queryForList("""
                SELECT a.id::text
                FROM ledger.accounts a
                LEFT JOIN ledger.entries e ON e.account_id = a.id
                GROUP BY a.id, a.balance
                HAVING a.balance <> COALESCE(SUM(
                    CASE WHEN e.direction = a.normal_balance THEN e.amount ELSE -e.amount END), 0)
                """, String.class);
        assertThat(mismatches).as("accounts whose balance != sum of entries").isEmpty();
    }
}
