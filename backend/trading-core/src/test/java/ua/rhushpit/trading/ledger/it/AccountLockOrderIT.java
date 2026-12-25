package ua.rhushpit.trading.ledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;

/**
 * ADR 0003 §10 "Account lock order": every posting must lock its accounts in one global order,
 * so concurrent postings can conflict (optimistic lock) but never deadlock.
 *
 * <p>Three postings run at the same moment over a cycle of accounts: A→B, B→C, C→A. Each posting
 * touches a different pair, so without a global order they can lock A→B, B→C and C→A and form a
 * cycle (Postgres SQLSTATE 40P01). With accounts locked by ascending id, P3 locks A before C and
 * no cycle is possible.
 *
 * <p>Postings go through {@code postInCurrentTransaction} inside a test-owned transaction with
 * <b>no retry</b>: with retry a deadlock would be retried away and the test could never see it.
 * Optimistic conflicts are expected and counted; only deadlocks fail the test.
 */
class AccountLockOrderIT extends BaseIT {

    private static final String USD = "USD";
    private static final String DEADLOCK_SQL_STATE = "40P01";
    private static final int ROUNDS = 50;
    private static final long INITIAL_BALANCE = 1_000_000L;
    private static final long TRANSFER_AMOUNT = 1L;
    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private PostTransactionService postTransactionService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @RepeatedTest(5)
    void concurrentPostingsOverAnAccountCycleNeverDeadlock() throws Exception {
        UUID a = fundedUserAccount();
        UUID b = fundedUserAccount();
        UUID c = fundedUserAccount();
        // debit account → credit account: money moves A→B, B→C, C→A
        List<UUID[]> cycle = List.of(new UUID[] {a, b}, new UUID[] {b, c}, new UUID[] {c, a});

        List<Outcome> outcomes = new ArrayList<>();
        CyclicBarrier startTogether = new CyclicBarrier(cycle.size());
        ExecutorService pool = Executors.newFixedThreadPool(cycle.size());
        try {
            for (int round = 0; round < ROUNDS; round++) {
                List<Future<Outcome>> futures = new ArrayList<>();
                for (int leg = 0; leg < cycle.size(); leg++) {
                    UUID from = cycle.get(leg)[0];
                    UUID to = cycle.get(leg)[1];
                    String reference = "lock-order:" + round + ":" + leg;
                    futures.add(pool.submit(postConcurrently(startTogether, reference, from, to)));
                }
                for (Future<Outcome> future : futures) {
                    outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                }
            }
        } finally {
            pool.shutdownNow();
        }

        long deadlocks =
                outcomes.stream().filter(o -> o.kind() == Kind.DEADLOCK).count();
        long posted = outcomes.stream().filter(o -> o.kind() == Kind.POSTED).count();
        assertThat(deadlocks)
                .as("postings must lock accounts in one global order")
                .isZero();
        assertThat(posted).as("the test must actually move money").isPositive();

        Map<UUID, Long> expected = new HashMap<>(Map.of(a, INITIAL_BALANCE, b, INITIAL_BALANCE, c, INITIAL_BALANCE));
        outcomes.stream().filter(o -> o.kind() == Kind.POSTED).forEach(o -> {
            expected.merge(o.from(), -TRANSFER_AMOUNT, Long::sum);
            expected.merge(o.to(), TRANSFER_AMOUNT, Long::sum);
        });
        expected.forEach((accountId, balance) ->
                assertThat(balanceOf(accountId)).as("balance of %s", accountId).isEqualTo(balance));
        assertLedgerReconciles();
    }

    private Callable<Outcome> postConcurrently(CyclicBarrier startTogether, String reference, UUID from, UUID to) {
        return () -> {
            startTogether.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            try {
                PostingResult result = transactionTemplate.execute(_ ->
                        postTransactionService.postInCurrentTransaction(posting(reference, from, to, TRANSFER_AMOUNT)));
                assertThat(result)
                        .as("balances are large enough, nothing may be rejected")
                        .isInstanceOf(Posted.class);
                return new Outcome(Kind.POSTED, from, to);
            } catch (RuntimeException ex) {
                if (hasSqlState(ex, DEADLOCK_SQL_STATE)) {
                    return new Outcome(Kind.DEADLOCK, from, to);
                }
                if (ex instanceof ObjectOptimisticLockingFailureException) {
                    return new Outcome(Kind.CONFLICT, from, to);
                }
                throw ex;
            }
        };
    }

    private UUID fundedUserAccount() {
        UUID userId = UUID.randomUUID();
        UUID account = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(userId, USD, AccountPurpose.USER));
        UUID treasury = transactionTemplate.execute(_ -> accountService.getSystemAccount(USD, AccountPurpose.TREASURY));
        PostingResult deposit = postTransactionService.post(
                posting("lock-order:deposit:" + account, treasury, account, INITIAL_BALANCE));
        assertThat(deposit).isInstanceOf(Posted.class);
        return account;
    }

    /**
     * One balanced posting: DEBIT {@code debitAccount}, CREDIT {@code creditAccount}.
     * For USER accounts (normal balance CREDIT) this moves money from the first to the second;
     * for a deposit, TREASURY (normal balance DEBIT) is debited.
     *
     * <p>The ledger only needs a balanced posting here, so plain DEPOSIT types are used for every leg.
     */
    private PostTransactionCommand posting(String reference, UUID debitAccount, UUID creditAccount, long amount) {
        return new PostTransactionCommand(
                reference,
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(debitAccount, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                creditAccount, Direction.CREDIT, amount, EntryType.DEPOSIT)));
    }

    private long balanceOf(UUID accountId) {
        Long balance =
                jdbcTemplate.queryForObject("SELECT balance FROM ledger.accounts WHERE id = ?", Long.class, accountId);
        return balance == null ? 0L : balance;
    }

    private static boolean hasSqlState(Throwable ex, String sqlState) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sqlState.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private enum Kind {
        POSTED,
        CONFLICT,
        DEADLOCK
    }

    private record Outcome(Kind kind, UUID from, UUID to) {}
}
