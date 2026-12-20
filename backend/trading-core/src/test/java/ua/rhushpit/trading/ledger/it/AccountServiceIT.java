package ua.rhushpit.trading.ledger.it;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;

class AccountServiceIT extends BaseIT {
    private static final UUID EXPECTED_TREASURY_USD_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldReturnSameAccountIdWhenCalledTwiceSequentially() {
        UUID userId = UUID.randomUUID();

        UUID firstId = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(userId, "USD", AccountPurpose.USER));
        UUID secondId = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(userId, "USD", AccountPurpose.USER));

        assertThat(firstId).isNotNull().isEqualTo(secondId);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'USER'",
                Integer.class,
                userId);
        assertThat(rowCount).isEqualTo(1);
    }

    @RepeatedTest(5)
    void shouldReturnSameAccountIdWhenCalledConcurrently() throws Exception {
        UUID userId = UUID.randomUUID();
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        Callable<UUID> task = () -> {
            readyLatch.countDown();
            startLatch.await();
            return transactionTemplate.execute(
                    _ -> accountService.getOrCreateUserAccount(userId, "AAPL", AccountPurpose.HOLD));
        };

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<UUID> future1 = executor.submit(task);
            Future<UUID> future2 = executor.submit(task);

            readyLatch.await();
            startLatch.countDown();

            UUID id1 = future1.get(5, TimeUnit.SECONDS);
            UUID id2 = future2.get(5, TimeUnit.SECONDS);

            assertThat(id1).isNotNull().isEqualTo(id2);
        }

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'AAPL' AND purpose = 'HOLD'",
                Integer.class,
                userId);
        assertThat(rowCount).isEqualTo(1);
    }

    @Test
    void shouldInitializeNewUserAccountWithZeroBalanceAndCreditNormalBalance() {
        UUID userId = UUID.randomUUID();

        UUID accountId = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(userId, "USD", AccountPurpose.USER));

        AccountEntity account = accountRepository.findById(accountId).orElseThrow();
        assertThat(account.getBalance()).isZero();
        assertThat(account.getNormalBalance()).isEqualTo(Direction.CREDIT);
        assertThat(account.getOwnerId()).isEqualTo(userId);
        assertThat(account.getPurpose()).isEqualTo(AccountPurpose.USER);
        assertThat(account.getAssetCode()).isEqualTo("USD");
    }

    @Test
    void shouldFindSeededSystemAccountFromV2Migration() {
        UUID treasuryUsdId = accountService.getSystemAccount("USD", AccountPurpose.TREASURY);

        assertThat(treasuryUsdId).isEqualTo(EXPECTED_TREASURY_USD_ID);
    }
}
