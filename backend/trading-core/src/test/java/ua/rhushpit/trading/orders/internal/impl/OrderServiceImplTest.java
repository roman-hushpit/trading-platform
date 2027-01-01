package ua.rhushpit.trading.orders.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.AssetService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.exception.UnsupportedAssetException;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.RejectionReason;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.matching.MatchingService;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderPage;
import ua.rhushpit.trading.orders.OrderResponse;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;
import ua.rhushpit.trading.orders.internal.data.mapper.OrderMapper;
import ua.rhushpit.trading.orders.internal.data.repository.OrderRepository;
import ua.rhushpit.trading.orders.internal.data.repository.OrderSpecifications;
import ua.rhushpit.trading.orders.internal.exception.ClientOrderIdConflictException;
import ua.rhushpit.trading.orders.internal.exception.InvalidOrderException;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    private static final UUID USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final PlatformUser USER = new PlatformUser(USER_ID);
    private static final String AAPL = "AAPL";
    private static final String USD = "USD";

    @Mock
    private RetryExecutor retryExecutor;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private AccountService accountService;

    @Mock
    private MatchingService matchingService;

    @Mock
    private PostTransactionService postTransactionService;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private AssetService assetService;

    @Mock
    private FeeService feeService;

    @Mock
    private OrderSpecifications orderSpecifications;

    private OrderServiceImpl service;

    @BeforeEach
    void setUp() {
        lenient()
                .when(retryExecutor.execute(eq(RetryProfile.CONCURRENCY_CONFLICT), any()))
                .thenAnswer(inv -> inv.<Supplier<?>>getArgument(1).get());
        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(null);
        });
        lenient().when(orderRepository.saveAndFlush(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(assetService.isTradableAsset(AAPL)).thenReturn(true);
        lenient().when(feeService.getTradingFee()).thenReturn(100L);
        service = new OrderServiceImpl(
                retryExecutor,
                transactionTemplate,
                accountService,
                matchingService,
                postTransactionService,
                orderRepository,
                new OrderMapper(),
                orderSpecifications,
                assetService,
                feeService);
    }

    @Test
    void shouldRejectNonTradableSymbolBeforeTouchingLedger() {
        CreateOrderRequest request =
                new CreateOrderRequest("client-usd-1", USD, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);
        when(orderRepository.findByClientOrderIdAndUserId("client-usd-1", USER_ID))
                .thenReturn(Optional.empty());
        when(assetService.isTradableAsset(USD)).thenReturn(false);

        assertThatThrownBy(() -> service.placeOrder(request, USER)).isInstanceOf(UnsupportedAssetException.class);

        verifyNoInteractions(accountService, postTransactionService, matchingService);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldCalculateBuyHoldWithWorstCaseFeeAndAcceptOrder() {
        CreateOrderRequest request =
                new CreateOrderRequest("client-buy-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        UUID userUsdId = UUID.randomUUID();
        UUID holdUsdId = UUID.randomUUID();
        UUID userAaplId = UUID.randomUUID();

        when(orderRepository.findByClientOrderIdAndUserId("client-buy-1", USER_ID))
                .thenReturn(Optional.empty());
        when(accountService.getOrCreateUserAccount(USER_ID, USD, AccountPurpose.USER))
                .thenReturn(userUsdId);
        when(accountService.getOrCreateUserAccount(USER_ID, USD, AccountPurpose.HOLD))
                .thenReturn(holdUsdId);
        when(accountService.getOrCreateUserAccount(USER_ID, AAPL, AccountPurpose.USER))
                .thenReturn(userAaplId);
        when(postTransactionService.postInCurrentTransaction(any())).thenReturn(new Posted(UUID.randomUUID(), false));

        OrderResponse response = service.placeOrder(request, USER);

        // Hold = 10 * 15_000 + 10 * 100 = 151_000
        long expectedHold = 151_000L;
        assertThat(response.created()).isTrue();
        assertThat(response.order().status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(response.order().heldAmount()).isEqualTo(expectedHold);

        ArgumentCaptor<PostTransactionCommand> txCaptor = ArgumentCaptor.forClass(PostTransactionCommand.class);
        verify(postTransactionService).postInCurrentTransaction(txCaptor.capture());

        PostTransactionCommand postedCmd = txCaptor.getValue();
        assertThat(postedCmd.type()).isEqualTo(TransactionType.ORDER_HOLD);
        assertThat(postedCmd.reference()).isEqualTo("order:" + response.order().id() + ":hold");
        assertThat(postedCmd.entries())
                .containsExactly(
                        new PostTransactionCommand.EntryLine(userUsdId, Direction.DEBIT, expectedHold, EntryType.HOLD),
                        new PostTransactionCommand.EntryLine(
                                holdUsdId, Direction.CREDIT, expectedHold, EntryType.HOLD));

        ArgumentCaptor<PlaceOrderCommand> placeCaptor = ArgumentCaptor.forClass(PlaceOrderCommand.class);
        verify(matchingService).enqueuePlace(placeCaptor.capture());
        assertThat(placeCaptor.getValue().orderId()).isEqualTo(response.order().id());
    }

    @Test
    void shouldCalculateSellHoldAsShareQuantityAndAcceptOrder() {
        CreateOrderRequest request = new CreateOrderRequest(
                "client-sell-1", AAPL, Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        UUID userAaplId = UUID.randomUUID();
        UUID holdAaplId = UUID.randomUUID();
        UUID userUsdId = UUID.randomUUID();

        when(orderRepository.findByClientOrderIdAndUserId("client-sell-1", USER_ID))
                .thenReturn(Optional.empty());
        when(accountService.getOrCreateUserAccount(USER_ID, AAPL, AccountPurpose.USER))
                .thenReturn(userAaplId);
        when(accountService.getOrCreateUserAccount(USER_ID, AAPL, AccountPurpose.HOLD))
                .thenReturn(holdAaplId);
        when(accountService.getOrCreateUserAccount(USER_ID, USD, AccountPurpose.USER))
                .thenReturn(userUsdId);
        when(postTransactionService.postInCurrentTransaction(any())).thenReturn(new Posted(UUID.randomUUID(), false));

        OrderResponse response = service.placeOrder(request, USER);

        assertThat(response.created()).isTrue();
        assertThat(response.order().status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(response.order().heldAmount()).isEqualTo(10L);

        ArgumentCaptor<PostTransactionCommand> txCaptor = ArgumentCaptor.forClass(PostTransactionCommand.class);
        verify(postTransactionService).postInCurrentTransaction(txCaptor.capture());
        assertThat(txCaptor.getValue().entries())
                .containsExactly(
                        new PostTransactionCommand.EntryLine(userAaplId, Direction.DEBIT, 10L, EntryType.HOLD),
                        new PostTransactionCommand.EntryLine(holdAaplId, Direction.CREDIT, 10L, EntryType.HOLD));
    }

    @Test
    void shouldThrowInvalidOrderExceptionWhenBuyHoldAmountOverflowsLong() {
        CreateOrderRequest overflowRequest = new CreateOrderRequest(
                "client-overflow-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, Long.MAX_VALUE / 2, 10L);

        when(orderRepository.findByClientOrderIdAndUserId("client-overflow-1", USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.placeOrder(overflowRequest, USER)).isInstanceOf(InvalidOrderException.class);

        verifyNoInteractions(accountService, postTransactionService, matchingService);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldThrowInvalidOrderWhenBuyFeeAdditionOverflowsLong() {
        // quantity * limitPrice fits in long, but adding quantity * FEE_PER_TRADE overflows
        long quantity = 1_000_000_000L;
        long limitPrice = (Long.MAX_VALUE - 50L) / quantity;
        CreateOrderRequest overflowRequest = new CreateOrderRequest(
                "client-overflow-fee", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, quantity, limitPrice);

        when(orderRepository.findByClientOrderIdAndUserId("client-overflow-fee", USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.placeOrder(overflowRequest, USER)).isInstanceOf(InvalidOrderException.class);

        verifyNoInteractions(accountService, postTransactionService, matchingService);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldSaveRejectedOrderAndSkipMatchingWhenLedgerRejectsHold() {
        CreateOrderRequest request = new CreateOrderRequest(
                "client-reject-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);
        UUID userUsdId = UUID.randomUUID();
        when(orderRepository.findByClientOrderIdAndUserId("client-reject-1", USER_ID))
                .thenReturn(Optional.empty());
        when(accountService.getOrCreateUserAccount(USER_ID, USD, AccountPurpose.USER))
                .thenReturn(userUsdId);
        when(accountService.getOrCreateUserAccount(USER_ID, USD, AccountPurpose.HOLD))
                .thenReturn(UUID.randomUUID());
        when(accountService.getOrCreateUserAccount(USER_ID, AAPL, AccountPurpose.USER))
                .thenReturn(UUID.randomUUID());
        when(postTransactionService.postInCurrentTransaction(any()))
                .thenReturn(new Rejected(RejectionReason.INSUFFICIENT_FUNDS, userUsdId));
        OrderResponse response = service.placeOrder(request, USER);
        assertThat(response.created()).isTrue();
        assertThat(response.order().status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(response.order().heldAmount()).isZero();
        verifyNoInteractions(matchingService);
    }

    @Test
    void shouldReturnExistingOrderWithoutPostingWhenIdempotentReplay() {
        CreateOrderRequest request = new CreateOrderRequest(
                "client-replay-1", AAPL, Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);
        UUID existingOrderId = UUID.randomUUID();
        OrderEntity existing = new OrderEntity(existingOrderId);
        existing.setClientOrderId("client-replay-1");
        existing.setUserId(USER_ID);
        existing.setType(OrderType.LIMIT);
        existing.setTimeInForce(TimeInForce.GTC);
        existing.markOpen();
        existing.setSymbol(AAPL);
        existing.setSide(Side.BUY);
        existing.setLimitPrice(15_000L);
        existing.setQuantity(10L);
        existing.setHeldAmount(151_000L);
        when(orderRepository.findByClientOrderIdAndUserId("client-replay-1", USER_ID))
                .thenReturn(Optional.of(existing));
        OrderResponse response = service.placeOrder(request, USER);
        assertThat(response.created()).isFalse();
        assertThat(response.order().id()).isEqualTo(existingOrderId);
        assertThat(response.order().status()).isEqualTo(OrderStatus.OPEN);
        verifyNoInteractions(accountService, postTransactionService, matchingService);
        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(assetService);
    }

    @Test
    void shouldThrowConflictWhenSameClientOrderIdHasDifferentPayload() {
        CreateOrderRequest request = new CreateOrderRequest(
                "client-conflict-1", AAPL, Side.SELL, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);
        OrderEntity existing = new OrderEntity(UUID.randomUUID());
        existing.setClientOrderId("client-conflict-1");
        existing.setUserId(USER_ID);
        existing.setType(OrderType.LIMIT);
        existing.setTimeInForce(TimeInForce.GTC);
        existing.markOpen();
        existing.setSymbol(AAPL);
        existing.setSide(Side.BUY); // differs from SELL
        existing.setLimitPrice(15_000L);
        existing.setQuantity(10L);
        when(orderRepository.findByClientOrderIdAndUserId("client-conflict-1", USER_ID))
                .thenReturn(Optional.of(existing));
        assertThatThrownBy(() -> service.placeOrder(request, USER)).isInstanceOf(ClientOrderIdConflictException.class);
        verifyNoInteractions(accountService, postTransactionService, matchingService);
    }

    @Test
    void shouldReturnOrderPageWithNextCursorWhenMoreOrdersExist() {
        UUID cursor = UUID.randomUUID();
        List<OrderStatus> statuses = List.of(OrderStatus.OPEN, OrderStatus.PARTIALLY_FILLED);
        int limit = 2;

        OrderEntity order1 = orderEntity(UUID.randomUUID(), OrderStatus.OPEN);
        OrderEntity order2 = orderEntity(UUID.randomUUID(), OrderStatus.PARTIALLY_FILLED);
        OrderEntity extraOrder3 = orderEntity(UUID.randomUUID(), OrderStatus.OPEN);

        Specification<OrderEntity> mockSpec = (_, _, _) -> null;
        when(orderSpecifications.byFilter(new OrderSpecifications.OrderFilter(USER_ID, statuses, cursor)))
                .thenReturn(mockSpec);
        when(orderRepository.findCursorPage(mockSpec, limit + 1)).thenReturn(List.of(order1, order2, extraOrder3));

        OrderPage page = service.getOrders(USER, statuses, cursor, limit);

        assertThat(page.hasMore()).isTrue();
        assertThat(page.items()).hasSize(2);
        assertThat(page.items()).extracting(OrderDetails::id).containsExactly(order1.getId(), order2.getId());
        assertThat(page.nextCursor()).isEqualTo(order2.getId());
    }

    private static OrderEntity orderEntity(UUID id, OrderStatus status) {
        OrderEntity entity = switch (status) {
            case ACCEPTED -> new OrderEntity(id, OrderStatus.ACCEPTED);
            case REJECTED -> new OrderEntity(id, OrderStatus.REJECTED);
            case OPEN -> {
                OrderEntity open = new OrderEntity(id, OrderStatus.ACCEPTED);
                open.markOpen();
                yield open;
            }
            case PARTIALLY_FILLED -> {
                OrderEntity partial = new OrderEntity(id, OrderStatus.ACCEPTED);
                partial.setSide(Side.SELL);
                partial.setQuantity(10L);
                partial.setHeldAmount(10L);
                partial.recordExecution(4L, 15_000L, 0L);
                yield partial;
            }
            case FILLED -> {
                OrderEntity filled = new OrderEntity(id, OrderStatus.ACCEPTED);
                filled.setSide(Side.SELL);
                filled.setQuantity(10L);
                filled.setHeldAmount(10L);
                filled.recordExecution(10L, 15_000L, 0L);
                yield filled;
            }
            case CANCELLED -> {
                OrderEntity cancelled = new OrderEntity(id, OrderStatus.ACCEPTED);
                cancelled.markCancelled();
                yield cancelled;
            }
        };

        entity.setClientOrderId("client-" + id);
        entity.setUserId(USER_ID);
        entity.setType(OrderType.LIMIT);
        entity.setTimeInForce(TimeInForce.GTC);
        entity.setSymbol(AAPL);
        entity.setSide(Side.BUY);
        entity.setLimitPrice(15_000L);
        entity.setQuantity(10L);
        return entity;
    }
}
