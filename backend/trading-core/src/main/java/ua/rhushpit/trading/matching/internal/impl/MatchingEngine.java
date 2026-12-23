package ua.rhushpit.trading.matching.internal.impl;

import static ua.rhushpit.trading.shared.model.Side.BUY;
import static ua.rhushpit.trading.shared.model.Side.SELL;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.matching.event.OrderCancelledEvent;
import ua.rhushpit.trading.matching.event.OrderRestedEvent;
import ua.rhushpit.trading.matching.event.TradeExecutedEvent;
import ua.rhushpit.trading.matching.internal.data.entity.BookEntryEntity;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.data.entity.TradeEntity;
import ua.rhushpit.trading.matching.internal.data.repository.BookEntryRepository;
import ua.rhushpit.trading.matching.internal.data.repository.MatchingCommandRepository;
import ua.rhushpit.trading.matching.internal.data.repository.TradeRepository;
import ua.rhushpit.trading.matching.internal.event.MatchingCommandQueued;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchingEngine {

    private static final int MAX_TRADES_PER_TRANSACTION = 100;

    private final MeterRegistry meterRegistry;
    private final Clock applicationClock;
    private final MatchingCommandRepository matchingCommandRepository;
    private final BookEntryRepository bookEntryRepository;
    private final TradeRepository tradeRepository;
    private final RetryExecutor retryExecutor;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final KeyedSerialExecutor symbolExecutor;

    public void matchAvailable() {
        matchingCommandRepository
                .findDistinctPendingSymbols()
                .forEach(symbol -> symbolExecutor.submit(symbol, this::processPendingCommands));
    }

    public void matchSecurity(MatchingCommandQueued command) {
        symbolExecutor.submit(command.symbol(), this::processPendingCommands);
    }

    private void processPendingCommands(String symbol) {
        AtomicBoolean hasNext = new AtomicBoolean(true);
        while (hasNext.get()) {
            var currentCommand = new AtomicReference<MatchingCommandEntity>();
            try {
                retryExecutor.execute(RetryProfile.MATCHING_WORKER, () -> {
                    transactionTemplate.executeWithoutResult(_ -> matchingCommandRepository
                            .findPendingCommandBySymbol(symbol)
                            .ifPresentOrElse(
                                    matchingCommandEntity -> {
                                        currentCommand.set(matchingCommandEntity);
                                        processCommand(matchingCommandEntity);
                                    },
                                    () -> hasNext.set(false)));
                    return null;
                });
            } catch (Exception ex) {
                MatchingCommandEntity failed = currentCommand.get();
                log.atError()
                        .setMessage("Matching worker halted after retries exhausted")
                        .addKeyValue("symbol", symbol)
                        .addKeyValue("commandSequence", failed != null ? failed.getSequence() : null)
                        .addKeyValue("commandType", failed != null ? failed.getType() : null)
                        .addKeyValue("orderId", failed != null ? failed.getOrderId() : null)
                        .addKeyValue("userId", failed != null ? failed.getUserId() : null)
                        .addKeyValue("exceptionType", ex.getClass().getSimpleName())
                        .setCause(ex)
                        .log();
                meterRegistry
                        .counter("matching.worker.failures", "symbol", symbol)
                        .increment();
                break;
            }
        }
    }

    private void processCommand(MatchingCommandEntity command) {
        switch (command.getType()) {
            case PLACE -> processPlace(command);
            case CANCEL -> processCancel(command);
            default -> throw new IllegalStateException("Unexpected value: " + command.getType());
        }
    }

    private void processPlace(MatchingCommandEntity command) {
        List<BookEntryEntity> makers = findCrossingMakers(command);

        long alreadyFilled = tradeRepository.sumFilledQuantity(command.getOrderId());
        long remainingQty = Math.subtractExact(command.getQuantity(), alreadyFilled);
        long nextFillNo = tradeRepository.nextFillNo(command.getOrderId());
        int tradeCount = 0;

        for (BookEntryEntity maker : makers) {
            if (remainingQty == 0L || tradeCount >= MAX_TRADES_PER_TRANSACTION) {
                break;
            }

            long executionPrice = maker.getLimitPrice();
            long filledQuantity = Math.min(remainingQty, maker.getRemainingQuantity());

            TradeEntity trade = recordTrade(command, maker, nextFillNo++, executionPrice, filledQuantity);
            tradeCount++;
            remainingQty -= filledQuantity;

            long makerRemaining = maker.getRemainingQuantity() - filledQuantity;
            if (makerRemaining == 0L) {
                bookEntryRepository.delete(maker);
            } else {
                maker.setRemainingQuantity(makerRemaining);
                bookEntryRepository.saveAndFlush(maker);
            }
            UUID buyOrderId = (command.getSide() == Side.BUY) ? command.getOrderId() : maker.getOrderId();
            UUID sellOrderId = (command.getSide() == Side.SELL) ? command.getOrderId() : maker.getOrderId();

            applicationEventPublisher.publishEvent(new TradeExecutedEvent(
                    trade.getId(),
                    command.getOrderId(),
                    trade.getFillNo(),
                    command.getSymbol(),
                    buyOrderId,
                    sellOrderId,
                    command.getSide(),
                    executionPrice,
                    filledQuantity,
                    trade.getCreatedAt().toInstant()));
        }
        // Fill cap reached with quantity still left: commit this batch and leave command pending for next iteration
        if (remainingQty > 0L && tradeCount >= MAX_TRADES_PER_TRANSACTION) {
            return;
        }
        if (remainingQty > 0L) {
            if (TimeInForce.GTC.equals(command.getTimeInForce())) {
                restInBook(command, remainingQty);
                applicationEventPublisher.publishEvent(new OrderRestedEvent(command.getOrderId()));
            } else {
                // TimeInForce.IOC: cancel unfilled remainder immediately
                applicationEventPublisher.publishEvent(
                        new OrderCancelledEvent(command.getOrderId(), command.getSymbol(), remainingQty));
            }
        }

        command.setProcessedAt(OffsetDateTime.now(applicationClock));
        matchingCommandRepository.save(command);
    }

    private void processCancel(MatchingCommandEntity command) {
        Optional<BookEntryEntity> bookEntryOpt = bookEntryRepository.findByOrderId(command.getOrderId());
        if (bookEntryOpt.isPresent()) {
            BookEntryEntity bookEntry = bookEntryOpt.get();
            long remainingQuantity = bookEntry.getRemainingQuantity();
            bookEntryRepository.delete(bookEntry);

            applicationEventPublisher.publishEvent(
                    new OrderCancelledEvent(command.getOrderId(), command.getSymbol(), remainingQuantity));
        }

        command.setProcessedAt(OffsetDateTime.now(applicationClock));
        matchingCommandRepository.save(command);
    }

    private List<BookEntryEntity> findCrossingMakers(MatchingCommandEntity command) {
        return switch (command.getSide()) {
            case BUY ->
                bookEntryRepository.findCrossingSells(
                        command.getSymbol(), command.getLimitPrice(), PageRequest.of(0, MAX_TRADES_PER_TRANSACTION));
            case SELL ->
                bookEntryRepository.findCrossingBuys(
                        command.getSymbol(), command.getLimitPrice(), PageRequest.of(0, MAX_TRADES_PER_TRANSACTION));
        };
    }

    private void restInBook(MatchingCommandEntity command, long remainingQty) {
        BookEntryEntity entry = new BookEntryEntity();
        entry.setOrderId(command.getOrderId());
        entry.setUserId(command.getUserId());
        entry.setSymbol(command.getSymbol());
        entry.setSide(command.getSide());
        entry.setLimitPrice(command.getLimitPrice());
        entry.setRemainingQuantity(remainingQty);
        entry.setBookSequence(bookEntryRepository.nextBookSequence());
        bookEntryRepository.save(entry);
    }

    private TradeEntity recordTrade(
            MatchingCommandEntity taker, BookEntryEntity maker, long fillNo, long executionPrice, long filledQuantity) {
        UUID buyerUserId = (taker.getSide() == BUY) ? taker.getUserId() : maker.getUserId();
        UUID sellerUserId = (taker.getSide() == SELL) ? taker.getUserId() : maker.getUserId();

        TradeEntity trade = new TradeEntity();
        trade.setSymbol(taker.getSymbol());
        trade.setTakerOrderId(taker.getOrderId());
        trade.setFillNo(fillNo);
        trade.setMakerOrderId(maker.getOrderId());
        trade.setTakerSide(taker.getSide());
        trade.setBuyerUserId(buyerUserId);
        trade.setSellerUserId(sellerUserId);
        trade.setPrice(executionPrice);
        trade.setQuantity(filledQuantity);

        return tradeRepository.saveAndFlush(trade);
    }
}
