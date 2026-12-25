package ua.rhushpit.trading.orders.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.orders.internal.api.OrderController;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

class OrderControllerIT extends BaseIT {
    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private AccountService accountService;

    @Autowired
    private PostTransactionService postTransactionService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldPlaceBuyLimitOrderAndHoldFunds() {
        UUID userId = OrderController.DUMMY_USER;

        fundUserAsset(userId, "USD", 200_000L);

        // 2. Place BUY 10 AAPL @ $150.00 (15,000 cents) -> hold = 10 * 15,000 + 10 * 100 = 151,000 cents
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-1", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderDetails response = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.id()).isNotNull();
        assertThat(response.clientOrderId()).isEqualTo("client-order-1");
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.symbol()).isEqualTo("AAPL");
        assertThat(response.side()).isEqualTo(Side.BUY);
        assertThat(response.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(response.quantity()).isEqualTo(10L);
        assertThat(response.limitPrice()).isEqualTo(15_000L);
        assertThat(response.heldAmount()).isEqualTo(151_000L);

        // 3. Verify ledger balances: USER USD = 49,000, HOLD USD = 151,000
        Long userBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'USER'",
                Long.class,
                userId);
        Long holdBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'HOLD'",
                Long.class,
                userId);
        assertThat(userBalance).isEqualTo(49_000L);
        assertThat(holdBalance).isEqualTo(151_000L);

        assertLedgerReconciles();

        // 4. Verify PLACE command was enqueued in matching
        Integer commandCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'PLACE'",
                Integer.class,
                response.id());
        assertThat(commandCount).isEqualTo(1);
    }

    @Test
    void shouldNotPlaceOrderForUnknownAsset() {
        var request = new CreateOrderRequest(
                "client-order-1", "XYZ", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        var errorResponse = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value())
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();

        assertThat(errorResponse).isNotNull();
        assertThat(errorResponse.getTitle()).isEqualTo("Unprocessable Content");
        assertThat(errorResponse.getDetail()).isEqualTo("Asset with code XYZ is not supported");
        assertThat(errorResponse.getStatus()).isEqualTo(422);

        assertLedgerReconciles();
    }

    @Test
    void shouldNotPlaceOrderForCurrency() {
        var request = new CreateOrderRequest(
                "client-order-1", "USD", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        var errorResponse = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value())
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();

        assertThat(errorResponse).isNotNull();
        assertThat(errorResponse.getTitle()).isEqualTo("Unprocessable Content");
        assertThat(errorResponse.getDetail()).isEqualTo("Asset with code USD is not supported");
        assertThat(errorResponse.getStatus()).isEqualTo(422);

        assertLedgerReconciles();
    }

    @Test
    void shouldNotCreateSecondOrderForSameClientIdAndContent() {
        UUID userId = OrderController.DUMMY_USER;

        fundUserAsset(userId, "USD", 200_000L);

        // 2. Place BUY 10 AAPL @ $150.00 (15,000 cents) -> hold = 10 * 15,000 + 10 * 100 = 151,000 cents
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-1", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderDetails response = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();
        OrderDetails secondResponse = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.clientOrderId()).isEqualTo("client-order-1");
        assertThat(response).isEqualTo(secondResponse);
        assertLedgerReconciles();

        // 4. Verify PLACE command was enqueued in matching
        Integer commandCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'PLACE'",
                Integer.class,
                response.id());
        assertThat(commandCount).isEqualTo(1);
    }

    @Test
    void shouldNotCreateSecondOrderForDifferContent() {
        UUID userId = OrderController.DUMMY_USER;

        fundUserAsset(userId, "USD", 200_000L);
        // 2. Place BUY 10 AAPL @ $150.00 (15,000 cents) -> hold = 10 * 15,000 + 10 * 100 = 151,000 cents
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-1", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderDetails response = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();
        CreateOrderRequest secondRequest = new CreateOrderRequest(
                "client-order-1", "AAPL", Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        ProblemDetail errorResponse = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(secondRequest)
                .exchange()
                .expectStatus()
                .is4xxClientError()
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();

        assertThat(errorResponse).isNotNull();
        assertThat(errorResponse.getTitle()).isEqualTo("Conflict");
        assertThat(errorResponse.getDetail()).isEqualTo("Order differs");
        assertThat(errorResponse.getStatus()).isEqualTo(409);

        assertLedgerReconciles();

        // 4. Verify PLACE command was enqueued in matching
        Integer commandCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'PLACE'",
                Integer.class,
                response.id());
        assertThat(commandCount).isEqualTo(1);
    }

    @Test
    void shouldRejectOrderWhenInsufficientFundsToBuy() {
        UUID userId = OrderController.DUMMY_USER;

        transactionTemplate.execute(_ -> accountService.getOrCreateUserAccount(userId, "USD", AccountPurpose.USER));

        // 2. Place BUY 10 AAPL @ $150.00 (15,000 cents) -> hold = 10 * 15,000 + 10 * 100 = 151,000 cents
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-1", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderDetails response = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.id()).isNotNull();
        assertThat(response.clientOrderId()).isEqualTo("client-order-1");
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.symbol()).isEqualTo("AAPL");
        assertThat(response.side()).isEqualTo(Side.BUY);
        assertThat(response.status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(response.quantity()).isEqualTo(10L);
        assertThat(response.limitPrice()).isEqualTo(15_000L);
        assertThat(response.heldAmount()).isEqualTo(0L);

        // 3. Verify ledger balances: USER USD = 49,000, HOLD USD = 151,000
        Long userBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'USER'",
                Long.class,
                userId);
        Long holdBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'HOLD'",
                Long.class,
                userId);
        assertThat(userBalance).isEqualTo(0L);
        assertThat(holdBalance).isEqualTo(0L);

        assertLedgerReconciles();

        // 4. Verify PLACE command was not enqueued in matching
        Integer commandCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'PLACE'",
                Integer.class,
                response.id());
        assertThat(commandCount).isEqualTo(0);
    }

    @Test
    void shouldPlaceSellLimitOrderAndHoldShares() {
        UUID userId = OrderController.DUMMY_USER;
        fundUserAsset(userId, "AAPL", 15L);

        CreateOrderRequest request = new CreateOrderRequest(
                "client-sell-1", "AAPL", Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderDetails response = restTestClient
                .post()
                .uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.id()).isNotNull();
        assertThat(response.side()).isEqualTo(Side.SELL);
        assertThat(response.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(response.heldAmount()).isEqualTo(10L);

        Long userAaplBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'AAPL' AND purpose = 'USER'",
                Long.class,
                userId);
        Long holdAaplBalance = jdbcTemplate.queryForObject(
                "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'AAPL' AND purpose = 'HOLD'",
                Long.class,
                userId);
        assertThat(userAaplBalance).isEqualTo(5L);
        assertThat(holdAaplBalance).isEqualTo(10L);

        assertLedgerReconciles();

        Integer commandCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matching.matching_commands WHERE order_id = ? AND type = 'PLACE'",
                Integer.class,
                response.id());
        assertThat(commandCount).isEqualTo(1);
    }

    @RepeatedTest(10)
    void shouldCreateOnlyOneOrderAndOneHoldWhenSameClientOrderIdSentConcurrently() throws Exception {
        UUID userId = OrderController.DUMMY_USER;
        fundUserAsset(userId, "USD", 500_000L);

        CreateOrderRequest request = new CreateOrderRequest(
                "concurrent-client-order-1", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        java.util.concurrent.CountDownLatch readyLatch = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);

        java.util.concurrent.Callable<org.springframework.test.web.servlet.client.EntityExchangeResult<OrderDetails>>
                submitTask = () -> {
                    readyLatch.countDown();
                    startLatch.await();
                    return restTestClient
                            .post()
                            .uri("/orders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(request)
                            .exchange()
                            .expectBody(OrderDetails.class)
                            .returnResult();
                };

        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var future1 = executor.submit(submitTask);
            var future2 = executor.submit(submitTask);

            readyLatch.await();
            startLatch.countDown();

            var result1 = future1.get(5, TimeUnit.SECONDS);
            var result2 = future2.get(5, TimeUnit.SECONDS);

            assertThat(List.of(result1.getStatus().value(), result2.getStatus().value()))
                    .containsExactlyInAnyOrder(201, 200);

            OrderDetails order1 = result1.getResponseBody();
            OrderDetails order2 = result2.getResponseBody();
            assertThat(order1).isNotNull();
            assertThat(order2).isNotNull();
            assertThat(order1.id()).isEqualTo(order2.id());

            Integer orderCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM orders.orders WHERE user_id = ? AND client_order_id = ?",
                    Integer.class,
                    userId,
                    "concurrent-client-order-1");
            assertThat(orderCount).isEqualTo(1);

            Integer holdTxCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ledger.transactions WHERE reference = ?",
                    Integer.class,
                    "order:" + order1.id() + ":hold");
            assertThat(holdTxCount).isEqualTo(1);

            Long userUsdBalance = jdbcTemplate.queryForObject(
                    "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'USER'",
                    Long.class,
                    userId);
            Long holdUsdBalance = jdbcTemplate.queryForObject(
                    "SELECT balance FROM ledger.accounts WHERE owner_id = ? AND asset_code = 'USD' AND purpose = 'HOLD'",
                    Long.class,
                    userId);
            assertThat(userUsdBalance).isEqualTo(349_000L);
            assertThat(holdUsdBalance).isEqualTo(151_000L);
        }

        assertLedgerReconciles();
    }

    private void fundUserAsset(UUID userId, String assetCode, long amount) {
        UUID treasuryId = accountService.getSystemAccount(assetCode, AccountPurpose.TREASURY);
        UUID userAccountId = transactionTemplate.execute(
                _ -> accountService.getOrCreateUserAccount(userId, assetCode, AccountPurpose.USER));

        postTransactionService.post(new PostTransactionCommand(
                "deposit:" + UUID.randomUUID(),
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(treasuryId, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                userAccountId, Direction.CREDIT, amount, EntryType.DEPOSIT))));
    }
}
