package ua.rhushpit.trading.ledger.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.TestcontainersConfiguration;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.exception.AccountNotFoundException;
import ua.rhushpit.trading.ledger.exception.IdempotencyConflictException;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.RejectionReason;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PostTransactionServiceIT {

    // Системні акаунти з V2 seed
    private static final UUID TREASURY_USD = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID FEES_USD = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID TREASURY_AAPL = UUID.fromString("10000000-0000-0000-0000-000000000003");
    private static final UUID SYSTEM_OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private PostTransactionService service;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private RetryExecutor retryExecutor;

    @AfterEach
    void cleanUp() {
        // Без @Transactional rollback-у немає
        jdbc.execute("TRUNCATE ledger.entries, ledger.transactions");
        jdbc.update("DELETE FROM ledger.accounts WHERE owner_id <> ?", SYSTEM_OWNER);
        jdbc.execute("UPDATE ledger.accounts SET balance = 0, version = 0");
    }

    @Test
    void depositIncreasesTreasuryAndUserBalances() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        PostingResult result = service.post(depositUsd("deposit:1", aliceUsd, 100_000L));

        assertThat(result).isInstanceOf(Posted.class);
        assertBalance(TREASURY_USD, 100_000L);
        assertBalance(aliceUsd, 100_000L);
        assertLedgerReconciles();
    }

    @Test
    void postInOpenTransactionFails() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        transactionTemplate.executeWithoutResult((_) -> {
            assertThatExceptionOfType(IllegalStateException.class)
                    .isThrownBy(() -> service.post(depositUsd("deposit:1", aliceUsd, 100_000L)));
        });

        assertBalance(TREASURY_USD, 0L);
        assertBalance(aliceUsd, 0L);
        assertLedgerReconciles();
    }

    @Test
    void postInCurrentTransactionWithoutTransactionFails() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        assertThatExceptionOfType(IllegalTransactionStateException.class)
                .isThrownBy(() -> service.postInCurrentTransaction(depositUsd("deposit:1", aliceUsd, 100_000L)));

        assertBalance(TREASURY_USD, 0L);
        assertBalance(aliceUsd, 0L);
        assertLedgerReconciles();
    }

    @Test
    void postingInCurrentTransactionIsRolledBackWithCallerTransaction() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(_ -> {
                    PostingResult result =
                            service.postInCurrentTransaction(depositUsd("deposit:1", aliceUsd, 100_000L));
                    assertThat(result).isInstanceOf(Posted.class); // the ledger itself succeeded

                    // the caller fails AFTER the ledger posting, e.g. saving the order failed
                    throw new IllegalStateException("caller failed after posting");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("caller failed after posting");

        // nothing from the ledger survived the caller's rollback
        assertBalance(TREASURY_USD, 0L);
        assertBalance(aliceUsd, 0L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger.transactions", Long.class))
                .isZero();
        assertLedgerReconciles();
    }

    @Test
    void fullTradeScenarioFromAdr() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");
        UUID aliceHoldUsd = createAccount(AccountPurpose.HOLD, "USD");

        UUID aliceAapl = createAccount(AccountPurpose.USER, "AAPL");

        UUID bobUsd = createAccount(AccountPurpose.USER, "USD");

        UUID bobAapl = createAccount(AccountPurpose.USER, "AAPL");

        UUID bobHoldAapl = createAccount(AccountPurpose.HOLD, "AAPL");
        // 1. Депозит Alice, USD (200 000)
        service.post(depositUsd("deposit:A:1", aliceUsd, 200_000L));
        // 2. Депозит Bob, AAPL (10 акцій)
        service.post(depositAapl("deposit:B:1", bobAapl, 10L));
        // 3. Hold Bob (SELL 10 AAPL)
        service.post(orderHold("order:B1:hold", bobAapl, bobHoldAapl, 10L));
        // 4. Hold Alice (BUY 10 AAPL @ $150 + $1 fee = 150 100)
        service.post(orderHold("order:A1:hold", aliceUsd, aliceHoldUsd, 150_100L));
        // 5. Угода по $148 (148 000 + 100 fee, 10 акцій)
        service.post(trade("trade:T1", aliceHoldUsd, bobUsd, FEES_USD, bobHoldAapl, aliceAapl, 148_000L, 100L, 10L));

        // 6. Release залишку Alice (150 100 - 148 100 = 2 000)
        var finalResult = service.post(holdRelease("order:A1:release", aliceHoldUsd, aliceUsd, 2_000L));

        assertThat(finalResult).isInstanceOf(Posted.class);
        assertBalance(TREASURY_USD, 200_000L);
        assertBalance(TREASURY_AAPL, 10L);
        assertBalance(aliceUsd, 51_900L);
        assertBalance(aliceHoldUsd, 0L);
        assertBalance(aliceAapl, 10L);
        assertBalance(bobAapl, 0L);
        assertBalance(bobHoldAapl, 0L);
        assertBalance(bobUsd, 148_000L);
        assertBalance(FEES_USD, 100L);

        assertLedgerReconciles();
    }

    @Test
    void insufficientFundsIsRejectedAndNothingIsWritten() {
        UUID aliceAapl = createAccount(AccountPurpose.USER, "AAPL");
        UUID aliceAaplHold = createAccount(AccountPurpose.HOLD, "AAPL");

        PostingResult post = service.post(orderHold("order:B1:hold", aliceAapl, aliceAaplHold, 10L));

        assertThat(post).isInstanceOf(Rejected.class);
        Rejected rejection = (Rejected) post;
        assertThat(rejection.reason()).isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
        assertThat(rejection.accountId()).isEqualTo(aliceAapl);

        assertBalance(aliceAapl, 0L);
        assertBalance(aliceAaplHold, 0L);
        assertLedgerReconciles();
    }

    @Test
    void sameReferenceIsReplayedAndAppliedOnce() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        PostingResult result = service.post(depositUsd("deposit:1", aliceUsd, 100_000L));

        assertThat(result).isInstanceOf(Posted.class);
        Posted posted = (Posted) result;
        assertThat(posted.replayed()).isFalse();
        assertThat(posted.transactionId()).isNotNull();
        assertBalance(TREASURY_USD, 100_000L);
        assertBalance(aliceUsd, 100_000L);

        PostingResult sameTransaction = service.post(depositUsd("deposit:1", aliceUsd, 100_000L));

        assertThat(sameTransaction).isInstanceOf(Posted.class);
        Posted secondPosted = (Posted) sameTransaction;
        assertThat(secondPosted.replayed()).isTrue();
        assertThat(secondPosted.transactionId()).isEqualTo(posted.transactionId());
        assertBalance(TREASURY_USD, 100_000L);
        assertBalance(aliceUsd, 100_000L);

        assertLedgerReconciles();
    }

    @Test
    void sameReferenceWithDifferentContentFails() {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        PostingResult result = service.post(depositUsd("deposit:1", aliceUsd, 100_000L));

        assertThat(result).isInstanceOf(Posted.class);
        Posted posted = (Posted) result;
        assertThat(posted.replayed()).isFalse();
        assertThat(posted.transactionId()).isNotNull();
        assertBalance(TREASURY_USD, 100_000L);
        assertBalance(aliceUsd, 100_000L);

        assertThatExceptionOfType(IdempotencyConflictException.class)
                .isThrownBy(() -> service.post(depositUsd("deposit:1", aliceUsd, 50_000L)));

        assertBalance(TREASURY_USD, 100_000L);
        assertBalance(aliceUsd, 100_000L);

        assertLedgerReconciles();
    }

    @Test
    void unknownAccountFails() {
        UUID unknownAccountId = UUID.randomUUID();
        assertThatExceptionOfType(AccountNotFoundException.class)
                .isThrownBy(() -> service.post(depositUsd("deposit:1", unknownAccountId, 100_000L)));
    }

    @RepeatedTest(10)
    void concurrentSameWithdrawalsAppliedOnce() throws Exception {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");
        UUID aliceHoldUsd = createAccount(AccountPurpose.HOLD, "USD");

        service.post(depositUsd("deposit:1", aliceUsd, 10_000L));

        Callable<PostingResult> firstHold =
                () -> service.post(orderHold("order:A1:hold", aliceUsd, aliceHoldUsd, 8_000L));
        Callable<PostingResult> secondHold =
                () -> service.post(orderHold("order:A1:hold", aliceUsd, aliceHoldUsd, 8_000L));

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Future<PostingResult> first = executor.submit(() -> {
                start.await();
                return firstHold.call();
            });
            Future<PostingResult> second = executor.submit(() -> {
                start.await();
                return secondHold.call();
            });
            start.countDown();

            List<PostingResult> results = List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
            assertThat(results)
                    .hasSize(2)
                    .allSatisfy(result -> assertThat(result).isInstanceOf(Posted.class))
                    .map(Posted.class::cast)
                    .satisfiesExactlyInAnyOrder(
                            posted -> assertThat(posted.replayed()).isFalse(),
                            posted -> assertThat(posted.replayed()).isTrue());

            assertThat(results)
                    .map(Posted.class::cast)
                    .extracting(Posted::transactionId)
                    .doesNotContainNull()
                    .satisfies(ids -> assertThat(new HashSet<>(ids)).hasSize(1));
        }

        assertBalance(aliceUsd, 2_000L);
        assertBalance(aliceHoldUsd, 8_000L);

        assertLedgerReconciles();
    }

    @RepeatedTest(10)
    void concurrentWithdrawalsNeverOverdraw() throws Exception {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");
        UUID aliceHoldUsd = createAccount(AccountPurpose.HOLD, "USD");

        service.post(depositUsd("deposit:1", aliceUsd, 10_000L));

        Callable<PostingResult> firstHold =
                () -> service.post(orderHold("order:A1:hold", aliceUsd, aliceHoldUsd, 8_000L));
        Callable<PostingResult> secondHold =
                () -> service.post(orderHold("order:A2:hold", aliceUsd, aliceHoldUsd, 8_000L));

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Future<PostingResult> first = executor.submit(() -> {
                start.await();
                return firstHold.call();
            });
            Future<PostingResult> second = executor.submit(() -> {
                start.await();
                return secondHold.call();
            });
            start.countDown();

            List<PostingResult> results = List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
            assertThat(results)
                    .satisfiesExactlyInAnyOrder(
                            result -> assertThat(result).isInstanceOf(Posted.class),
                            result -> assertThat(result)
                                    .matches(r -> r instanceof Rejected(var reason, var ignored)
                                            && reason.equals(RejectionReason.INSUFFICIENT_FUNDS)));
        }

        assertBalance(aliceUsd, 2_000L);
        assertBalance(aliceHoldUsd, 8_000L);

        assertLedgerReconciles();
    }

    @RepeatedTest(10)
    void concurrentCallersWithSharedRetryBothSucceed() throws Exception {
        UUID aliceUsd = createAccount(AccountPurpose.USER, "USD");

        Callable<PostingResult> first = () -> postAsCaller(depositUsd("deposit:1", aliceUsd, 10_000L));
        Callable<PostingResult> second = () -> postAsCaller(depositUsd("deposit:2", aliceUsd, 10_000L));

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Future<PostingResult> f1 = executor.submit(() -> {
                start.await();
                return first.call();
            });
            Future<PostingResult> f2 = executor.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();

            assertThat(List.of(f1.get(5, TimeUnit.SECONDS), f2.get(5, TimeUnit.SECONDS)))
                    .allSatisfy(result -> assertThat(result).isInstanceOf(Posted.class));
        }

        // both deposits applied exactly once, no lost update
        assertBalance(aliceUsd, 20_000L);
        assertBalance(TREASURY_USD, 20_000L);
        assertLedgerReconciles();
    }

    /** How orders/matching will call the ledger: caller owns the transaction AND the retry. */
    private PostingResult postAsCaller(PostTransactionCommand command) {
        return retryExecutor.execute(
                RetryProfile.LEDGER_POSTING,
                () -> transactionTemplate.execute(_ -> service.postInCurrentTransaction(command)));
    }

    private UUID createAccount(AccountPurpose purpose, String assetCode) {
        AccountEntity account = new AccountEntity();
        account.setOwnerId(UUID.randomUUID());
        account.setPurpose(purpose);
        account.setAssetCode(assetCode);
        account.setNormalBalance(Direction.CREDIT); // USER і HOLD завжди credit-normal
        account.setBalance(0L);
        return accountRepository.save(account).getId();
    }

    private PostTransactionCommand depositUsd(String reference, UUID userAccount, long amount) {
        return deposit(reference, TREASURY_USD, userAccount, amount);
    }

    private PostTransactionCommand depositAapl(String reference, UUID userAccount, long amount) {
        return deposit(reference, TREASURY_AAPL, userAccount, amount);
    }

    private PostTransactionCommand orderHold(String reference, UUID userAccount, UUID holdAccount, long amount) {
        return new PostTransactionCommand(
                reference,
                TransactionType.ORDER_HOLD,
                List.of(
                        new PostTransactionCommand.EntryLine(userAccount, Direction.DEBIT, amount, EntryType.HOLD),
                        new PostTransactionCommand.EntryLine(holdAccount, Direction.CREDIT, amount, EntryType.HOLD)));
    }

    private PostTransactionCommand trade(
            String reference,
            UUID buyerHoldUsd,
            UUID sellerUserUsd,
            UUID feesUsd,
            UUID sellerHoldAsset,
            UUID buyerUserAsset,
            long tradeAmountUsd,
            long feeAmountUsd,
            long assetQuantity) {
        return new PostTransactionCommand(
                reference,
                TransactionType.TRADE,
                List.of(
                        new PostTransactionCommand.EntryLine(
                                buyerHoldUsd, Direction.DEBIT, tradeAmountUsd, EntryType.TRADE_PAYMENT),
                        new PostTransactionCommand.EntryLine(
                                buyerHoldUsd, Direction.DEBIT, feeAmountUsd, EntryType.FEE),
                        new PostTransactionCommand.EntryLine(
                                sellerUserUsd, Direction.CREDIT, tradeAmountUsd, EntryType.TRADE_PROCEEDS),
                        new PostTransactionCommand.EntryLine(feesUsd, Direction.CREDIT, feeAmountUsd, EntryType.FEE),
                        new PostTransactionCommand.EntryLine(
                                sellerHoldAsset, Direction.DEBIT, assetQuantity, EntryType.SHARES_DELIVERY),
                        new PostTransactionCommand.EntryLine(
                                buyerUserAsset, Direction.CREDIT, assetQuantity, EntryType.SHARES_DELIVERY)));
    }

    private PostTransactionCommand holdRelease(String reference, UUID holdAccount, UUID userAccount, long amount) {
        return new PostTransactionCommand(
                reference,
                TransactionType.HOLD_RELEASE,
                List.of(
                        new PostTransactionCommand.EntryLine(
                                holdAccount, Direction.DEBIT, amount, EntryType.HOLD_RELEASE),
                        new PostTransactionCommand.EntryLine(
                                userAccount, Direction.CREDIT, amount, EntryType.HOLD_RELEASE)));
    }

    private PostTransactionCommand deposit(String reference, UUID treasuryAccount, UUID userAccount, long amount) {
        return new PostTransactionCommand(
                reference,
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(
                                treasuryAccount, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                userAccount, Direction.CREDIT, amount, EntryType.DEPOSIT)));
    }

    private void assertBalance(UUID accountId, long expected) {
        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .as("balance of %s", accountId)
                .isEqualTo(expected);
    }

    /**
     * Інваріант з ADR: кешований баланс кожного акаунта == сума його entries за правилом проведення.
     */
    private void assertLedgerReconciles() {
        List<String> mismatches = jdbc.queryForList("""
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
