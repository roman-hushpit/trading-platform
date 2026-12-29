package ua.rhushpit.trading.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

/**
 * Test data for end-to-end trading scenarios. Everything is created through the production services, so holds,
 * matching commands and postings are real. State is read back with plain SQL, independently of the code under test.
 */
@TestComponent
public class TradingTestSupport {

    private static final String USD = "USD";
    private static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Duration MATCHING_TIMEOUT = Duration.ofSeconds(5);

    private final AccountService accountService;
    private final PostTransactionService postTransactionService;
    private final OrderService orderService;
    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;

    public TradingTestSupport(
            AccountService accountService,
            PostTransactionService postTransactionService,
            OrderService orderService,
            TransactionTemplate transactionTemplate,
            JdbcTemplate jdbcTemplate) {
        this.accountService = accountService;
        this.postTransactionService = postTransactionService;
        this.orderService = orderService;
        this.transactionTemplate = transactionTemplate;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---- Users and funding ----

    public PlatformUser userWithUsd(long cents) {
        return userWith(USD, cents);
    }

    public PlatformUser userWithShares(String symbol, long quantity) {
        return userWith(symbol, quantity);
    }

    /** Deposits from the treasury. Can be called several times to give one user both money and shares. */
    public void deposit(PlatformUser user, String assetCode, long amount) {
        UUID treasury = accountService.getSystemAccount(assetCode, AccountPurpose.TREASURY);
        UUID userAccount = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(user.id(), assetCode, AccountPurpose.USER));

        var result = postTransactionService.post(new PostTransactionCommand(
                "deposit:" + UUID.randomUUID(),
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(treasury, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                userAccount, Direction.CREDIT, amount, EntryType.DEPOSIT))));
        assertThat(result).as("deposit of %s %s", amount, assetCode).isInstanceOf(Posted.class);
    }

    // ---- Orders ----

    public UUID buyGtc(PlatformUser user, String symbol, long quantity, long limitPrice) {
        return place(user, symbol, Side.BUY, TimeInForce.GTC, quantity, limitPrice);
    }

    public UUID sellGtc(PlatformUser user, String symbol, long quantity, long limitPrice) {
        return place(user, symbol, Side.SELL, TimeInForce.GTC, quantity, limitPrice);
    }

    public UUID buyIoc(PlatformUser user, String symbol, long quantity, long limitPrice) {
        return place(user, symbol, Side.BUY, TimeInForce.IOC, quantity, limitPrice);
    }

    public UUID sellIoc(PlatformUser user, String symbol, long quantity, long limitPrice) {
        return place(user, symbol, Side.SELL, TimeInForce.IOC, quantity, limitPrice);
    }

    /**
     * Places an order and checks that it was accepted, so a badly funded test fails here and not later. Returns after
     * commit; matching runs asynchronously, so call {@link #awaitMatching(String)} before asserting. Orders placed one
     * after another are matched in that order.
     */
    public UUID place(
            PlatformUser user, String symbol, Side side, TimeInForce timeInForce, long quantity, long limitPrice) {
        var request = new CreateOrderRequest(
                "it-" + UUID.randomUUID(), symbol, side, OrderType.LIMIT, timeInForce, quantity, limitPrice);
        OrderDetails order = orderService.placeOrder(request, user).order();
        assertThat(order.status()).as("status of the newly placed order").isEqualTo(OrderStatus.ACCEPTED);
        return order.id();
    }

    /**
     * Waits until the worker has processed every command of the symbol. A timeout usually means that settlement threw
     * and the worker halted the symbol: look for "Matching worker halted" in the log.
     */
    public void awaitMatching(String symbol) {
        await("all matching commands for " + symbol + " are processed")
                .atMost(MATCHING_TIMEOUT)
                .until(() -> pendingCommands(symbol) == 0L);
    }

    // ---- Reading state ----

    /** Balance of a user's account; 0 if the account does not exist. */
    public long balance(PlatformUser user, String assetCode, AccountPurpose purpose) {
        return balance(user.id(), assetCode, purpose);
    }

    public long feesUsd() {
        return balance(SYSTEM_OWNER_ID, USD, AccountPurpose.FEES);
    }

    public OrderState order(UUID orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT status, filled_quantity, held_amount, consumed_amount FROM orders.orders WHERE id = ?",
                (rs, _) -> new OrderState(
                        OrderStatus.valueOf(rs.getString("status")),
                        rs.getLong("filled_quantity"),
                        rs.getLong("held_amount"),
                        rs.getLong("consumed_amount")),
                orderId);
    }

    /** Fills of the order, oldest trade first. */
    public List<Fill> fills(UUID orderId) {
        return jdbcTemplate.query(
                """
                SELECT f.trade_id, f.quantity, f.price, f.fee
                FROM orders.order_fills f
                JOIN matching.trades t ON t.id = f.trade_id
                WHERE f.order_id = ?
                ORDER BY t.created_at, t.fill_no
                """,
                (rs, _) -> new Fill(
                        rs.getObject("trade_id", UUID.class),
                        rs.getLong("quantity"),
                        rs.getLong("price"),
                        rs.getLong("fee")),
                orderId);
    }

    /** Number of ledger transactions with this reference, for example {@code order:{id}:release}. */
    public long postings(String reference) {
        return count("SELECT COUNT(*) FROM ledger.transactions WHERE reference = ?", reference);
    }

    /** Number of CANCEL commands ever enqueued for the order, processed or not. */
    public long cancelCommands(UUID orderId) {
        return count("SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'CANCEL'", orderId);
    }

    // ---- Reconciliation (ADR 0003 §15) ----

    /**
     * Checks that data duplicated between matching, orders and ledger agrees. Call it after {@link
     * #awaitMatching(String)}, when no command is in progress.
     */
    public void assertTradingReconciles() {
        assertNoRows("book entries whose remaining quantity != order quantity - filled quantity", """
                SELECT b.order_id::text
                FROM matching.book_entries b
                LEFT JOIN orders.orders o ON o.id = b.order_id
                WHERE o.id IS NULL OR b.remaining_quantity <> o.quantity - o.filled_quantity
                """);

        assertNoRows("symbols whose best bid >= best ask", """
                SELECT symbol
                FROM matching.book_entries
                GROUP BY symbol
                HAVING MAX(limit_price) FILTER (WHERE side = 'BUY') >= MIN(limit_price) FILTER (WHERE side = 'SELL')
                """);

        assertNoRows("trades without exactly one matching fill for each of their two orders", """
                SELECT t.id::text
                FROM matching.trades t
                LEFT JOIN orders.order_fills f ON f.trade_id = t.id
                GROUP BY t.id
                HAVING COUNT(f.id) <> 2
                    OR COUNT(f.id) FILTER (WHERE f.order_id IN (t.taker_order_id, t.maker_order_id)
                        AND f.quantity = t.quantity AND f.price = t.price) <> 2
                """);

        assertNoRows("fills without a trade", """
                SELECT f.id::text
                FROM orders.order_fills f
                LEFT JOIN matching.trades t ON t.id = f.trade_id
                WHERE t.id IS NULL
                """);

        assertNoRows("orders whose filled quantity or consumed amount != sum of fills", """
                SELECT o.id::text
                FROM orders.orders o
                LEFT JOIN orders.order_fills f ON f.order_id = o.id
                GROUP BY o.id
                HAVING o.filled_quantity <> COALESCE(SUM(f.quantity), 0)
                    OR o.consumed_amount <> COALESCE(SUM(
                        CASE WHEN o.side = 'BUY' THEN f.quantity * f.price + f.fee ELSE f.quantity END), 0)
                """);

        assertThat(feesUsd())
                .as("FEES balance == sum of fees over fills")
                .isEqualTo(count("SELECT COALESCE(SUM(fee), 0)::bigint FROM orders.order_fills"));
    }

    public record OrderState(OrderStatus status, long filledQuantity, long heldAmount, long consumedAmount) {}

    public record Fill(UUID tradeId, long quantity, long price, long fee) {}

    private PlatformUser userWith(String assetCode, long amount) {
        var user = new PlatformUser(UUID.randomUUID());
        deposit(user, assetCode, amount);
        return user;
    }

    private long balance(UUID ownerId, String assetCode, AccountPurpose purpose) {
        return count("""
                SELECT COALESCE(SUM(balance), 0)::bigint
                FROM ledger.accounts
                WHERE owner_id = ? AND asset_code = ? AND purpose = ?
                """, ownerId, assetCode, purpose.name());
    }

    private void assertNoRows(String description, String sql) {
        assertThat(jdbcTemplate.queryForList(sql, String.class)).as(description).isEmpty();
    }

    private long pendingCommands(String symbol) {
        return count(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE symbol = ? AND processed_at IS NULL", symbol);
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }
}
