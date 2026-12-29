package ua.rhushpit.trading.orders.internal.event;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.matching.event.OrderCancelledEvent;
import ua.rhushpit.trading.matching.event.OrderRestedEvent;
import ua.rhushpit.trading.matching.event.TradeExecutedEvent;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;
import ua.rhushpit.trading.orders.internal.data.repository.OrderFillRepository;
import ua.rhushpit.trading.orders.internal.data.repository.OrderRepository;
import ua.rhushpit.trading.orders.internal.exception.SettlementInvariantViolationException;
import ua.rhushpit.trading.orders.internal.impl.FeeService;
import ua.rhushpit.trading.shared.model.Side;

@Service
@RequiredArgsConstructor
public class EventHandlerService {
    private static final String USD = "USD";
    private final OrderFillRepository orderFillRepository;
    private final OrderRepository orderRepository;
    private final FeeService feeService;
    private final AccountService accountService;
    private final PostTransactionService transactionService;

    @Transactional(propagation = Propagation.MANDATORY)
    public void handleOrderRested(OrderRestedEvent event) {
        OrderEntity order = getLiveOrder(event.orderId());
        order.markOpen();

        orderRepository.save(order);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void handleOrderCancelled(OrderCancelledEvent event) {
        OrderEntity order = getLiveOrder(event.orderId());
        order.markCancelled();
        order = orderRepository.saveAndFlush(order);

        var releaseSymbol = order.getSide() == Side.BUY ? USD : event.symbol();
        var userAccount = accountService.getOrCreateUserAccount(order.getUserId(), releaseSymbol, AccountPurpose.HOLD);
        releaseHold(releaseSymbol, userAccount, order);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void handleTradeExecuted(TradeExecutedEvent event) {
        var tradeFee = feeService.getTradingFee();
        if (eventDuplicated(event, tradeFee)) {
            return;
        }
        var buyOrder = getLiveOrder(event.buyOrderId());
        var sellOrder = getLiveOrder(event.sellOrderId());
        // load accounts
        var buyerHoldUsd = accountService.getOrCreateUserAccount(buyOrder.getUserId(), USD, AccountPurpose.HOLD);
        var sellerUserUsd = accountService.getOrCreateUserAccount(sellOrder.getUserId(), USD, AccountPurpose.USER);
        var sellerHoldAsset = accountService.getOrCreateUserAccount(
                sellOrder.getUserId(), sellOrder.getSymbol(), AccountPurpose.HOLD);
        var buyerUserAsset =
                accountService.getOrCreateUserAccount(buyOrder.getUserId(), sellOrder.getSymbol(), AccountPurpose.USER);
        var feesUsd = accountService.getSystemAccount(USD, AccountPurpose.FEES);

        var reference = String.format("trade:%s:%d", event.takerOrderId(), event.fillNumber());

        var tradeAmountUsd = Math.multiplyExact(event.quantity(), event.price());

        var tradeCommand = trade(
                reference,
                buyerHoldUsd,
                sellerUserUsd,
                feesUsd,
                sellerHoldAsset,
                buyerUserAsset,
                tradeAmountUsd,
                tradeFee,
                event.quantity());

        var result = transactionService.postInCurrentTransaction(tradeCommand);

        switch (result) {
            case Posted _: {
                settleOrderFill(buyOrder, event.quantity(), event.price(), tradeFee, USD, buyerHoldUsd);
                settleOrderFill(sellOrder, event.quantity(), event.price(), 0L, event.symbol(), sellerHoldAsset);
                break;
            }
            case Rejected r:
                throw new SettlementInvariantViolationException(
                        String.format(
                                "Trade rejected with reason %s", r.reason().name()),
                        event.takerOrderId(),
                        reference);
        }
    }

    private OrderEntity getLiveOrder(UUID orderId) {
        var order = orderRepository
                .findById(orderId)
                .orElseThrow(() -> new SettlementInvariantViolationException("Order not found", orderId));
        if (!order.isLive()) {
            throw new SettlementInvariantViolationException("Order is not live", orderId);
        }
        return order;
    }

    private void settleOrderFill(
            OrderEntity order, long quantity, long price, long fee, String releaseAsset, UUID holdAccount) {
        order.recordExecution(quantity, price, fee);
        var savedOrder = orderRepository.saveAndFlush(order);

        if (savedOrder.getStatus() == OrderStatus.FILLED) {
            releaseHold(releaseAsset, holdAccount, savedOrder);
        }
    }

    private void releaseHold(String releaseAsset, UUID holdAccount, OrderEntity order) {
        long remainingHold = Math.subtractExact(order.getHeldAmount(), order.getConsumedAmount());
        if (remainingHold > 0L) {
            var holdReleaseReference = String.format("order:%s:release", order.getId());
            var userAccount =
                    accountService.getOrCreateUserAccount(order.getUserId(), releaseAsset, AccountPurpose.USER);
            PostTransactionCommand holdReleaseCommand =
                    holdRelease(holdReleaseReference, holdAccount, userAccount, remainingHold);
            PostingResult holdReleaseResult = transactionService.postInCurrentTransaction(holdReleaseCommand);
            switch (holdReleaseResult) {
                case Posted _:
                    // all good
                    break;
                case Rejected r:
                    throw new SettlementInvariantViolationException(
                            String.format(
                                    "Hold release rejected with reason %s",
                                    r.reason().name()),
                            order.getId(),
                            holdReleaseReference);
            }
        }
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

    private boolean eventDuplicated(TradeExecutedEvent event, long tradeFee) {
        long takerFee = Side.BUY.equals(event.takerSide()) ? tradeFee : 0;
        int takerInserted = orderFillRepository.insertIgnoreConflict(
                UuidCreator.getTimeOrderedEpoch(),
                event.tradeId(),
                event.takerOrderId(),
                event.quantity(),
                event.price(),
                takerFee,
                event.executedAt());
        if (takerInserted == 0) {
            // event already processed
            return true;
        }
        long makerFee = Side.SELL.equals(event.takerSide()) ? tradeFee : 0;
        var makerOrderId = event.takerOrderId().equals(event.buyOrderId()) ? event.sellOrderId() : event.buyOrderId();
        int makerInserted = orderFillRepository.insertIgnoreConflict(
                UuidCreator.getTimeOrderedEpoch(),
                event.tradeId(),
                makerOrderId,
                event.quantity(),
                event.price(),
                makerFee,
                event.executedAt());
        if (makerInserted == 0) {
            throw new SettlementInvariantViolationException(
                    "Maker order fill not inserted. Inconsistent state", makerOrderId);
        }
        return false;
    }
}
