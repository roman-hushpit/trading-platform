package ua.rhushpit.trading.orders.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.common.TradingTestSupport;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.orders.CancellationResult;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.orders.internal.api.OrderController;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

class OrderControllerIT extends BaseIT {
    public static final String AAPL = "AAPL";

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrderService orderService;

    @Autowired
    private TradingTestSupport trading;

    @Test
    void shouldPlaceBuyLimitOrderAndHoldFunds() {
        UUID userId = OrderController.DUMMY_USER;

        fundUserAsset(userId, "USD", 200_000L);

        // 2. Place BUY 10 AAPL @ $150.00 (15,000 cents) -> hold = 10 * 15,000 + 10 * 100 = 151,000 cents
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
        assertThat(response.symbol()).isEqualTo(AAPL);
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
                "client-order-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
                "client-order-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
                "client-order-1", AAPL, Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
                "client-order-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
        assertThat(response.symbol()).isEqualTo(AAPL);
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
        fundUserAsset(userId, AAPL, 15L);

        CreateOrderRequest request = new CreateOrderRequest(
                "client-sell-1", AAPL, Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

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
                "concurrent-client-order-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        CountDownLatch readyLatch = new java.util.concurrent.CountDownLatch(2);
        CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);

        Callable<EntityExchangeResult<OrderDetails>> submitTask = () -> {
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

    @Test
    void shouldGetExistingOrder() {
        UUID userId = OrderController.DUMMY_USER;
        var limitPrice = 14_900L;
        var symbol = AAPL;
        var quantity = 10L;
        trading.deposit(new PlatformUser(userId), "USD", 200_000L);
        UUID orderId = trading.buyGtc(new PlatformUser(userId), symbol, quantity, limitPrice);
        trading.awaitMatching(symbol);

        TradingTestSupport.OrderState order = trading.order(orderId);

        OrderDetails response = restTestClient
                .get()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(OrderDetails.class)
                .returnResult()
                .getResponseBody();

        assertThat(response)
                .extracting(
                        "id",
                        "userId",
                        "type",
                        "timeInForce",
                        "status",
                        "symbol",
                        "side",
                        "limitPrice",
                        "filledQuantity",
                        "heldAmount",
                        "consumedAmount",
                        "quantity")
                .containsExactly(
                        orderId,
                        userId,
                        OrderType.LIMIT,
                        TimeInForce.GTC,
                        order.status(),
                        AAPL,
                        Side.BUY,
                        limitPrice,
                        order.filledQuantity(),
                        order.heldAmount(),
                        order.consumedAmount(),
                        quantity);

        trading.assertTradingReconciles();
    }

    @Test
    void shouldReturnNotFoundForUnknownOrder() {
        ProblemDetail response = restTestClient
                .get()
                .uri("/orders/{orderId}", UUID.randomUUID())
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).extracting(ProblemDetail::getStatus).isEqualTo(404);
    }

    @Test
    void shouldCancelExistingOrder() {
        UUID userId = OrderController.DUMMY_USER;
        PlatformUser platformUser = new PlatformUser(userId);
        var limitPrice = 14_900L;
        var symbol = AAPL;
        var quantity = 10L;
        trading.deposit(platformUser, "USD", 200_000L);
        UUID orderId = trading.buyGtc(platformUser, symbol, quantity, limitPrice);
        trading.awaitMatching(symbol);

        restTestClient
                .delete()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isAccepted();

        trading.awaitMatching(symbol);

        TradingTestSupport.OrderState order = trading.order(orderId);
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.consumedAmount()).isEqualTo(0L);
        assertThat(order.filledQuantity()).isEqualTo(0L);
        assertThat(order.heldAmount()).isEqualTo(150_000L);

        long usdBalance = trading.balance(platformUser, "USD", AccountPurpose.USER);
        long holdBalance = trading.balance(platformUser, "USD", AccountPurpose.HOLD);
        assertThat(usdBalance).isEqualTo(200_000L);
        assertThat(holdBalance).isEqualTo(0L);

        var fills = trading.fills(orderId);
        assertThat(fills).isEmpty();

        assertLedgerReconciles();
        trading.assertTradingReconciles();
    }

    @Test
    void shouldCancelPartiallyFilledOrder() {
        UUID userId = OrderController.DUMMY_USER;
        PlatformUser buyer = new PlatformUser(userId);
        var symbol = AAPL;
        var quantity = 10L;
        trading.deposit(buyer, "USD", 200_000L);

        PlatformUser seller = trading.userWithShares(AAPL, quantity);

        // when
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        trading.sellIoc(seller, AAPL, 5L, 15_000L);
        trading.awaitMatching(AAPL);

        restTestClient
                .delete()
                .uri("/orders/{orderId}", buyOrderId)
                .exchange()
                .expectStatus()
                .isAccepted();

        trading.awaitMatching(symbol);

        TradingTestSupport.OrderState order = trading.order(buyOrderId);
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.consumedAmount()).isEqualTo(75_100L);
        assertThat(order.filledQuantity()).isEqualTo(5L);
        assertThat(order.heldAmount()).isEqualTo(151_000L);

        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long holdBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        assertThat(usdBalance).isEqualTo(124_900L);
        assertThat(holdBalance).isEqualTo(0L);

        var buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15000L, 100L));

        assertLedgerReconciles();
        trading.assertTradingReconciles();
    }

    @Test
    void shouldReturnNotFoundWhenCancellingUnknownOrder() {
        restTestClient
                .delete()
                .uri("/orders/{orderId}", UUID.randomUUID())
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    @Test
    void shouldNotExposeOrCancelOrderOfAnotherUser() {
        // given: a live order that belongs to somebody other than the calling user
        PlatformUser owner = trading.userWithUsd(200_000L);
        UUID orderId = trading.buyGtc(owner, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // when / then
        restTestClient
                .get()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isNotFound();
        restTestClient
                .delete()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isNotFound();

        // the order is untouched
        assertThat(trading.cancelCommands(orderId)).isZero();
        assertThat(trading.order(orderId).status()).isEqualTo(OrderStatus.OPEN);
        assertThat(trading.balance(owner, "USD", AccountPurpose.HOLD)).isEqualTo(150_000L);
    }

    @Test
    void shouldAcceptRepeatedCancelWhileFirstIsStillPending() {
        PlatformUser user = new PlatformUser(OrderController.DUMMY_USER);
        trading.deposit(user, "USD", 200_000L);
        UUID orderId = trading.buyGtc(user, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // Both calls join one transaction: the worker cannot see the first command before commit, so it is
        // guaranteed to be pending when the second call arrives.
        transactionTemplate.executeWithoutResult(_ -> {
            assertThat(orderService.cancelOrder(orderId, user)).isInstanceOf(CancellationResult.Accepted.class);
            assertThat(orderService.cancelOrder(orderId, user)).isInstanceOf(CancellationResult.Accepted.class);
        });
        trading.awaitMatching(AAPL);

        assertCancelledOnce(orderId, user);
    }

    @Test
    void shouldReturnNoContentWhenOrderIsAlreadyCancelled() {
        PlatformUser user = new PlatformUser(OrderController.DUMMY_USER);
        trading.deposit(user, "USD", 200_000L);
        UUID orderId = trading.buyGtc(user, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        restTestClient
                .delete()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isAccepted();
        trading.awaitMatching(AAPL);
        restTestClient
                .delete()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isNoContent();

        assertCancelledOnce(orderId, user);
    }

    @Test
    void shouldReturnErrorWhenOrderInNotCanceledFinalState() {
        UUID userId = OrderController.DUMMY_USER;
        var limitPrice = 14_900L;
        var quantity = 10L;

        PlatformUser seller = trading.userWithShares(AAPL, quantity);
        PlatformUser buyer = new PlatformUser(userId);
        trading.deposit(buyer, "USD", 200_000L);

        trading.sellGtc(seller, AAPL, quantity, limitPrice);
        UUID orderId = trading.buyGtc(buyer, AAPL, quantity, limitPrice);
        trading.awaitMatching(AAPL);

        restTestClient
                .delete()
                .uri("/orders/{orderId}", orderId)
                .exchange()
                .expectStatus()
                .isEqualTo(409);

        TradingTestSupport.OrderState order = trading.order(orderId);
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @RepeatedTest(20)
    void shouldCancelExistingOrderWhenCalledTwiceWithoutError() throws Exception {
        UUID userId = OrderController.DUMMY_USER;
        PlatformUser platformUser = new PlatformUser(userId);
        var limitPrice = 14_900L;
        var symbol = AAPL;
        var quantity = 10L;
        trading.deposit(platformUser, "USD", 200_000L);
        UUID orderId = trading.buyGtc(platformUser, symbol, quantity, limitPrice);
        trading.awaitMatching(symbol);

        Callable<RestTestClient.ResponseSpec> cancel =
                () -> restTestClient.delete().uri("/orders/{orderId}", orderId).exchange();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Future<RestTestClient.ResponseSpec> first = executor.submit(() -> {
                start.await();
                return cancel.call();
            });
            Future<RestTestClient.ResponseSpec> second = executor.submit(() -> {
                start.await();
                return cancel.call();
            });
            start.countDown();

            RestTestClient.ResponseSpec responseSpec1 = first.get(5, TimeUnit.SECONDS);
            RestTestClient.ResponseSpec responseSpec2 = second.get(5, TimeUnit.SECONDS);

            responseSpec1.expectStatus().is2xxSuccessful();
            responseSpec2.expectStatus().is2xxSuccessful();
        }

        // Wait for the worker: otherwise it may still be running while the next repetition cleans the database.
        trading.awaitMatching(symbol);
        assertCancelledOnce(orderId, platformUser);
    }

    /** Expects a BUY funded with exactly 200_000 and cancelled without any fills. */
    private void assertCancelledOnce(UUID orderId, PlatformUser user) {
        assertThat(trading.cancelCommands(orderId)).isEqualTo(1L);
        assertThat(trading.order(orderId).status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(trading.postings(String.format("order:%s:release", orderId))).isEqualTo(1L);
        assertThat(trading.balance(user, "USD", AccountPurpose.USER)).isEqualTo(200_000L);
        assertThat(trading.balance(user, "USD", AccountPurpose.HOLD)).isZero();

        assertLedgerReconciles();
        trading.assertTradingReconciles();
    }

    private void fundUserAsset(UUID userId, String assetCode, long amount) {
        trading.deposit(new PlatformUser(userId), assetCode, amount);
    }
}
