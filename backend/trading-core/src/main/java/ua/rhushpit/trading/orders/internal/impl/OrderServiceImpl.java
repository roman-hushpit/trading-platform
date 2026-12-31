package ua.rhushpit.trading.orders.internal.impl;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.AssetService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.exception.UnsupportedAssetException;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.matching.CancelOrderCommand;
import ua.rhushpit.trading.matching.MatchingService;
import ua.rhushpit.trading.orders.CancellationResult;
import ua.rhushpit.trading.orders.CancellationResultReason;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderPage;
import ua.rhushpit.trading.orders.OrderResponse;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;
import ua.rhushpit.trading.orders.internal.data.mapper.OrderMapper;
import ua.rhushpit.trading.orders.internal.data.repository.OrderRepository;
import ua.rhushpit.trading.orders.internal.exception.ClientOrderIdConflictException;
import ua.rhushpit.trading.orders.internal.exception.InvalidOrderException;
import ua.rhushpit.trading.orders.internal.exception.OrderNotFoundException;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private static final String USD = "USD";
    private final RetryExecutor retryExecutor;
    private final TransactionTemplate transactionTemplate;
    private final AccountService accountService;
    private final MatchingService matchingService;
    private final PostTransactionService postTransactionService;
    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final AssetService assetService;
    private final FeeService feeService;

    @Override
    public OrderResponse placeOrder(CreateOrderRequest order, PlatformUser user) {
        return retryExecutor.execute(
                RetryProfile.CONCURRENCY_CONFLICT,
                () -> transactionTemplate.execute((_) -> {
                    Optional<OrderEntity> existingOrder =
                            orderRepository.findByClientOrderIdAndUserId(order.clientOrderId(), user.id());
                    return existingOrder
                            .map(orderEntity -> {
                                if (verifySameOrder(orderEntity, order)) {
                                    OrderDetails details = orderMapper.toDomain(orderEntity);
                                    return new OrderResponse(details, false);
                                }
                                throw new ClientOrderIdConflictException("Order differs");
                            })
                            .orElseGet(() -> createNewOrder(order, user));
                }));
    }

    @Override
    public CancellationResult cancelOrder(UUID orderId, PlatformUser user) {
        return transactionTemplate.execute((_) -> {
            Optional<OrderEntity> orderEntity = orderRepository.findByIdAndUserId(orderId, user.id());
            if (orderEntity.isEmpty()) {
                return new CancellationResult.NotFound();
            }
            OrderEntity order = orderEntity.get();
            if (order.isLive()) {
                CancelOrderCommand command = new CancelOrderCommand(orderId, user.id(), order.getSymbol());
                matchingService.enqueueCancel(command);
                return new CancellationResult.Accepted(orderMapper.toDomain(order));
            }
            var reason = switch (order.getStatus()) {
                case CANCELLED -> CancellationResultReason.ALREADY_CANCELLED;
                case FILLED -> CancellationResultReason.ALREADY_FILLED;
                case REJECTED -> CancellationResultReason.REJECTED;
                case ACCEPTED, OPEN, PARTIALLY_FILLED ->
                    throw new IllegalStateException("Order can't be live at this point");
            };
            return new CancellationResult.NotCancellable(orderMapper.toDomain(order), reason);
        });
    }

    @Override
    public OrderDetails getOrder(UUID orderId, PlatformUser user) {
        return orderRepository
                .findByIdAndUserId(orderId, user.id())
                .map(orderMapper::toDomain)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
    }

    @Override
    public OrderPage getOrders(PlatformUser user, UUID cursor, int limit) {
        Pageable pageRequest = PageRequest.of(0, limit + 1);
        List<OrderEntity> rows = (cursor == null)
                ? orderRepository.findByUserIdOrderByIdDesc(user.id(), pageRequest)
                : orderRepository.findByUserIdAndIdLessThanOrderByIdDesc(user.id(), cursor, pageRequest);

        boolean hasMore = rows.size() > limit;
        List<OrderDetails> items =
                rows.stream().limit(limit).map(orderMapper::toDomain).toList();

        UUID nextCursor = hasMore ? items.getLast().id() : null;
        return new OrderPage(items, nextCursor, hasMore);
    }

    private OrderResponse createNewOrder(CreateOrderRequest order, PlatformUser user) {
        if (!assetService.isTradableAsset(order.symbol())) {
            throw new UnsupportedAssetException("Asset with code " + order.symbol() + " is not supported");
        }
        var orderId = UuidCreator.getTimeOrderedEpoch();
        var amount = calculateHoldAmount(order);
        PostTransactionCommand command = buildPostTransactionCommand(order, user, orderId, amount);

        PostingResult result = postTransactionService.postInCurrentTransaction(command);
        return switch (result) {
            case Posted _ -> {
                matchingService.enqueuePlace(orderMapper.toPlaceCommand(orderId, order, user));
                OrderEntity saved =
                        orderRepository.saveAndFlush(orderMapper.toAcceptedEntity(orderId, order, user, amount));
                yield new OrderResponse(orderMapper.toDomain(saved), true);
            }
            case Rejected _ -> {
                OrderEntity saved = orderRepository.saveAndFlush(orderMapper.toRejectedEntity(orderId, order, user));
                yield new OrderResponse(orderMapper.toDomain(saved), true);
            }
        };
    }

    private @NonNull PostTransactionCommand buildPostTransactionCommand(
            CreateOrderRequest order, PlatformUser user, UUID orderId, long amount) {
        var reference = String.format("order:%s:hold", orderId);
        UUID debitAccount;
        UUID creditAccount;
        if (Side.BUY.equals(order.side())) {
            debitAccount = accountService.getOrCreateUserAccount(user.id(), USD, AccountPurpose.USER);
            creditAccount = accountService.getOrCreateUserAccount(user.id(), USD, AccountPurpose.HOLD);
            // account for security
            accountService.getOrCreateUserAccount(user.id(), order.symbol(), AccountPurpose.USER);
        } else {
            debitAccount = accountService.getOrCreateUserAccount(user.id(), order.symbol(), AccountPurpose.USER);
            creditAccount = accountService.getOrCreateUserAccount(user.id(), order.symbol(), AccountPurpose.HOLD);
            // account for money transfer
            accountService.getOrCreateUserAccount(user.id(), USD, AccountPurpose.USER);
        }
        var debitUser = new PostTransactionCommand.EntryLine(debitAccount, Direction.DEBIT, amount, EntryType.HOLD);
        var creditHold = new PostTransactionCommand.EntryLine(creditAccount, Direction.CREDIT, amount, EntryType.HOLD);
        return new PostTransactionCommand(reference, TransactionType.ORDER_HOLD, List.of(debitUser, creditHold));
    }

    private long calculateHoldAmount(CreateOrderRequest order) {
        try {
            if (Side.BUY.equals(order.side())) {
                return Math.addExact(
                        Math.multiplyExact(order.quantity(), order.limitPrice()),
                        Math.multiplyExact(order.quantity(), feeService.getTradingFee()));
            }

            return order.quantity();
        } catch (ArithmeticException e) {
            throw new InvalidOrderException("Invalid order amount");
        }
    }

    private boolean verifySameOrder(OrderEntity orderEntity, CreateOrderRequest order) {
        return orderEntity.getSymbol().equals(order.symbol())
                && orderEntity.getSide().equals(order.side())
                && orderEntity.getType().equals(order.orderType())
                && orderEntity.getTimeInForce().equals(order.timeInForce())
                && orderEntity.getQuantity() == (order.quantity())
                && orderEntity.getLimitPrice() == (order.limitPrice());
    }
}
