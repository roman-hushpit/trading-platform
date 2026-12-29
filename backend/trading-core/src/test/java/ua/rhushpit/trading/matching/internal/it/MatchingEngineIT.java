package ua.rhushpit.trading.matching.internal.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.matching.MatchingService;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.matching.internal.data.entity.BookEntryEntity;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.data.entity.TradeEntity;
import ua.rhushpit.trading.matching.internal.data.repository.BookEntryRepository;
import ua.rhushpit.trading.matching.internal.data.repository.MatchingCommandRepository;
import ua.rhushpit.trading.matching.internal.data.repository.TradeRepository;
import ua.rhushpit.trading.matching.internal.event.MatchingCommandQueued;
import ua.rhushpit.trading.matching.internal.impl.MatchingEngine;
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.orders.internal.event.OrderEventListener;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

class MatchingEngineIT extends BaseIT {

    private static final String SYMBOL = "AAPL";
    private static final long LIMIT_PRICE = 15_000L;

    /**
     * Cuts settlement off: these tests feed the engine directly with orders that do not exist in the orders module.
     * Settlement is covered by SettlementIT.
     */
    @MockitoBean
    private OrderEventListener orderEventListener;

    @Autowired
    private MatchingEngine matchingEngine;

    @Autowired
    private MatchingService matchingService;

    @Autowired
    private MatchingCommandRepository matchingCommandRepository;

    @Autowired
    private BookEntryRepository bookEntryRepository;

    @Autowired
    private TradeRepository tradeRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void shouldRestUnmatchedGtcOrder() {
        MatchingCommandEntity command = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 4L, TimeInForce.GTC);

        scheduleAndAwaitProcessing(SYMBOL);

        BookEntryEntity restingOrder =
                bookEntryRepository.findByOrderId(command.getOrderId()).orElseThrow();
        assertThat(restingOrder.getRemainingQuantity()).isEqualTo(4L);
        assertThat(restingOrder.getLimitPrice()).isEqualTo(LIMIT_PRICE);
        assertCommandProcessed(command);
    }

    @Test
    void shouldCancelUnfilledIocQuantityWhenBookIsEmpty() {
        MatchingCommandEntity command = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 4L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        assertThat(bookEntryRepository.findByOrderId(command.getOrderId())).isEmpty();
        assertCommandProcessed(command);
    }

    @Test
    void shouldRemoveMakerFromBookAfterFullExecution() {
        BookEntryEntity maker = restOrder(SYMBOL, Side.SELL, 14_900L, 3L);
        MatchingCommandEntity taker = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 3L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        List<TradeEntity> trades = tradesFor(taker.getOrderId());
        assertThat(trades).hasSize(1);
        assertThat(trades.getFirst().getMakerOrderId()).isEqualTo(maker.getOrderId());
        assertThat(trades.getFirst().getQuantity()).isEqualTo(3L);
        assertThat(maker.getUserId()).isNotEqualTo(taker.getUserId());
        assertThat(trades.getFirst().getBuyerUserId()).isEqualTo(taker.getUserId());
        assertThat(trades.getFirst().getSellerUserId()).isEqualTo(maker.getUserId());
        assertThat(bookEntryRepository.findByOrderId(maker.getOrderId())).isEmpty();
        assertCommandProcessed(taker);
    }

    @Test
    void shouldKeepOnlyUnfilledMakerQuantityInBook() {
        BookEntryEntity maker = restOrder(SYMBOL, Side.SELL, 14_900L, 10L);
        MatchingCommandEntity taker = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 4L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        assertThat(tradesFor(taker.getOrderId())).singleElement().satisfies(trade -> {
            assertThat(trade.getMakerOrderId()).isEqualTo(maker.getOrderId());
            assertThat(trade.getQuantity()).isEqualTo(4L);
        });
        assertThat(bookEntryRepository
                        .findByOrderId(maker.getOrderId())
                        .orElseThrow()
                        .getRemainingQuantity())
                .isEqualTo(6L);
    }

    @Test
    void shouldMatchByBestPriceThenEarliestBookSequence() {
        BookEntryEntity firstAtBestPrice = restOrder(SYMBOL, Side.SELL, 14_900L, 1L);
        BookEntryEntity secondAtBestPrice = restOrder(SYMBOL, Side.SELL, 14_900L, 1L);
        BookEntryEntity nextBestPrice = restOrder(SYMBOL, Side.SELL, 14_950L, 1L);
        BookEntryEntity worstPrice = restOrder(SYMBOL, Side.SELL, 15_000L, 1L);
        MatchingCommandEntity taker = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 4L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        List<TradeEntity> trades = tradesFor(taker.getOrderId());
        assertThat(trades)
                .extracting(TradeEntity::getMakerOrderId)
                .containsExactly(
                        firstAtBestPrice.getOrderId(),
                        secondAtBestPrice.getOrderId(),
                        nextBestPrice.getOrderId(),
                        worstPrice.getOrderId());
        assertThat(trades).extracting(TradeEntity::getPrice).containsExactly(14_900L, 14_900L, 14_950L, 15_000L);
    }

    @Test
    void shouldExecuteAtMakerPriceRatherThanTakerLimitPrice() {
        restOrder(SYMBOL, Side.SELL, 14_900L, 1L);
        MatchingCommandEntity taker = enqueuePlace(SYMBOL, Side.BUY, 15_000L, 1L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        assertThat(tradesFor(taker.getOrderId())).singleElement().satisfies(trade -> {
            assertThat(trade.getPrice()).isEqualTo(14_900L);
            assertThat(trade.getPrice()).isNotEqualTo(taker.getLimitPrice());
        });
    }

    @Test
    void shouldProcess101MakersInTwoBatchesWithContinuousFillNumbers() {
        for (int index = 0; index < 101; index++) {
            restOrder(SYMBOL, Side.SELL, LIMIT_PRICE, 1L);
        }
        MatchingCommandEntity taker = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 101L, TimeInForce.IOC);

        // The first transaction is capped at 100 fills; the next pass finishes the still-pending command.
        scheduleAndAwaitProcessing(SYMBOL);

        List<TradeEntity> trades = tradesFor(taker.getOrderId());
        assertThat(trades).hasSize(101);
        assertThat(trades)
                .extracting(TradeEntity::getFillNo)
                .containsExactlyElementsOf(
                        LongStream.rangeClosed(1L, 101L).boxed().toList());
        assertCommandProcessed(taker);
    }

    @Test
    void shouldFinishAllFillsForFirstCommandBeforeProcessingNextCommandForSymbol() {
        for (int index = 0; index < 102; index++) {
            restOrder(SYMBOL, Side.SELL, LIMIT_PRICE, 1L);
        }
        MatchingCommandEntity first = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 101L, TimeInForce.IOC);
        MatchingCommandEntity second = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 1L, TimeInForce.IOC);

        scheduleAndAwaitProcessing(SYMBOL);

        List<TradeEntity> firstTrades = tradesFor(first.getOrderId());
        List<TradeEntity> secondTrades = tradesFor(second.getOrderId());
        assertThat(firstTrades).hasSize(101);
        assertThat(secondTrades).singleElement();
        assertThat(firstTrades.stream()
                        .map(TradeEntity::getCreatedAt)
                        .max(Comparator.naturalOrder())
                        .orElseThrow())
                .isBeforeOrEqualTo(secondTrades.getFirst().getCreatedAt());
        assertCommandProcessed(first);
        assertCommandProcessed(second);
    }

    @Test
    void shouldRemoveCancelledOrder() {
        BookEntryEntity restingOrder = restOrder(SYMBOL, Side.BUY, LIMIT_PRICE, 7L);
        MatchingCommandEntity cancel = enqueueCancel(restingOrder.getOrderId(), SYMBOL);

        scheduleAndAwaitProcessing(SYMBOL);

        assertThat(bookEntryRepository.findByOrderId(restingOrder.getOrderId())).isEmpty();
        assertCommandProcessed(cancel);
    }

    @Test
    void shouldProcessCancelForOrderNotInBook() {
        MatchingCommandEntity cancel = enqueueCancel(UUID.randomUUID(), SYMBOL);

        scheduleAndAwaitProcessing(SYMBOL);

        assertCommandProcessed(cancel);
    }

    @Test
    void shouldContinueProcessingOtherSymbolAfterPoisonCommand() {
        MatchingCommandEntity poison = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 1L, TimeInForce.GTC);
        // Simulate inconsistent persisted state: this order already occupies the book, so resting it again fails
        // the database's unique order-id constraint and leaves its command pending.
        restOrder(poison.getOrderId(), SYMBOL, Side.BUY, LIMIT_PRICE, 1L);

        restOrder("MSFT", Side.SELL, LIMIT_PRICE, 1L);
        MatchingCommandEntity healthy = enqueuePlace("MSFT", Side.BUY, LIMIT_PRICE, 1L, TimeInForce.IOC);

        double previousFailures = workerFailureCount(SYMBOL);
        matchingEngine.matchSecurity(new MatchingCommandQueued(SYMBOL));
        await().atMost(Duration.ofSeconds(5)).until(() -> workerFailureCount(SYMBOL) > previousFailures);
        scheduleAndAwaitProcessing("MSFT");

        assertCommandPending(poison);
        assertCommandProcessed(healthy);
        assertThat(tradesFor(healthy.getOrderId())).hasSize(1);
        assertBookNotCrossed(SYMBOL);
        assertBookNotCrossed("MSFT");
    }

    @Test
    void shouldRecoverPersistedCommandsWhenMatchingAvailableRuns() {
        restOrder(SYMBOL, Side.SELL, LIMIT_PRICE, 2L);
        MatchingCommandEntity command = enqueuePlace(SYMBOL, Side.BUY, LIMIT_PRICE, 2L, TimeInForce.IOC);

        // Recovery uses the production executor, so wait for the worker rather than racing the database assertion.
        matchingEngine.matchAvailable();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertCommandProcessed(command));
        assertThat(tradesFor(command.getOrderId())).hasSize(1);
        assertBookNotCrossed(SYMBOL);
    }

    @Test
    void shouldProcessQueuedPlaceThroughApplicationEventListenerAndExecutor() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PlaceOrderCommand placeOrderCommand =
                new PlaceOrderCommand(orderId, userId, SYMBOL, TimeInForce.IOC, Side.BUY, LIMIT_PRICE, 1L);
        MatchingCommandEntity command = transactionTemplate.execute(_ -> {
            matchingService.enqueuePlace(placeOrderCommand);
            return matchingCommandRepository.findAll().stream()
                    .filter(candidate -> candidate.getOrderId().equals(orderId))
                    .findFirst()
                    .orElseThrow();
        });

        // The transaction commits before the Modulith listener dispatches the queued command asynchronously.
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertCommandProcessed(command));
        assertThat(tradesFor(orderId)).isEmpty();
        assertThat(bookEntryRepository.findByOrderId(orderId)).isEmpty();
        assertBookNotCrossed(SYMBOL);
    }

    private void scheduleAndAwaitProcessing(String symbol) {
        matchingEngine.matchSecurity(new MatchingCommandQueued(symbol));
        await().atMost(Duration.ofSeconds(5))
                .until(() -> matchingCommandRepository
                        .findPendingCommandBySymbol(symbol)
                        .isEmpty());
        assertBookNotCrossed(symbol);
    }

    private double workerFailureCount(String symbol) {
        Counter counter = meterRegistry
                .find("matching.worker.failures")
                .tag("symbol", symbol)
                .counter();
        return counter == null ? 0.0 : counter.count();
    }

    private MatchingCommandEntity enqueuePlace(
            String symbol, Side side, long limitPrice, long quantity, TimeInForce timeInForce) {
        MatchingCommandEntity command = new MatchingCommandEntity();
        command.setSymbol(symbol);
        command.setType(CommandType.PLACE);
        command.setOrderId(UUID.randomUUID());
        command.setUserId(userId());
        command.setTimeInForce(timeInForce);
        command.setSide(side);
        command.setLimitPrice(limitPrice);
        command.setQuantity(quantity);
        return matchingCommandRepository.saveAndFlush(command);
    }

    private MatchingCommandEntity enqueueCancel(UUID orderId, String symbol) {
        MatchingCommandEntity command = new MatchingCommandEntity();
        command.setSymbol(symbol);
        command.setType(CommandType.CANCEL);
        command.setOrderId(orderId);
        command.setUserId(userId());
        return matchingCommandRepository.saveAndFlush(command);
    }

    private BookEntryEntity restOrder(String symbol, Side side, long price, long quantity) {
        return restOrder(UUID.randomUUID(), symbol, side, price, quantity);
    }

    private BookEntryEntity restOrder(UUID orderId, String symbol, Side side, long price, long quantity) {
        BookEntryEntity entry = new BookEntryEntity();
        entry.setOrderId(orderId);
        entry.setUserId(userId());
        entry.setSymbol(symbol);
        entry.setSide(side);
        entry.setLimitPrice(price);
        entry.setRemainingQuantity(quantity);
        entry.setBookSequence(bookEntryRepository.nextBookSequence());
        return bookEntryRepository.saveAndFlush(entry);
    }

    private List<TradeEntity> tradesFor(UUID takerOrderId) {
        return tradeRepository.findAll().stream()
                .filter(trade -> trade.getTakerOrderId().equals(takerOrderId))
                .sorted(Comparator.comparingLong(TradeEntity::getFillNo))
                .toList();
    }

    private void assertBookNotCrossed(String symbol) {
        var bookEntries = bookEntryRepository.findAll().stream()
                .filter(entry -> entry.getSymbol().equals(symbol))
                .toList();
        var bestBid = bookEntries.stream()
                .filter(entry -> entry.getSide() == Side.BUY)
                .mapToLong(BookEntryEntity::getLimitPrice)
                .max();
        var bestAsk = bookEntries.stream()
                .filter(entry -> entry.getSide() == Side.SELL)
                .mapToLong(BookEntryEntity::getLimitPrice)
                .min();

        if (bestBid.isPresent() && bestAsk.isPresent()) {
            assertThat(bestBid.getAsLong())
                    .as("best bid must be below best ask for %s", symbol)
                    .isLessThan(bestAsk.getAsLong());
        }
    }

    private void assertCommandProcessed(MatchingCommandEntity command) {
        assertThat(matchingCommandRepository
                        .findById(command.getSequence())
                        .orElseThrow()
                        .getProcessedAt())
                .as("command sequence %s should be marked processed", command.getSequence())
                .isNotNull();
    }

    private void assertCommandPending(MatchingCommandEntity command) {
        assertThat(matchingCommandRepository
                        .findById(command.getSequence())
                        .orElseThrow()
                        .getProcessedAt())
                .as("poison command sequence %s should remain pending", command.getSequence())
                .isNull();
    }

    private UUID userId() {
        return UUID.randomUUID();
    }
}
