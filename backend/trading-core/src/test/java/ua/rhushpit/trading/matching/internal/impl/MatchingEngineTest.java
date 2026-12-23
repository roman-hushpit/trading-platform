package ua.rhushpit.trading.matching.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionStatus;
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
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@ExtendWith(MockitoExtension.class)
class MatchingEngineTest {

    private static final String SYMBOL = "AAPL";
    private static final UUID ORDER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID MAKER_ORDER_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID TRADE_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");
    private static final UUID TAKER_USER_ID = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID MAKER_USER_ID = UUID.fromString("30000000-0000-0000-0000-000000000002");
    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");
    private static final Clock APPLICATION_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private MeterRegistry meterRegistry;

    @Mock
    private MatchingCommandRepository matchingCommandRepository;

    @Mock
    private BookEntryRepository bookEntryRepository;

    @Mock
    private TradeRepository tradeRepository;

    @Mock
    private RetryExecutor retryExecutor;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private KeyedSerialExecutor symbolExecutor;

    private MatchingEngine matchingEngine;

    @BeforeEach
    void setUp() {
        lenient()
                .when(retryExecutor.execute(eq(RetryProfile.MATCHING_WORKER), any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(1).get());
        lenient()
                .doAnswer(invocation -> {
                    Consumer<TransactionStatus> callback = invocation.getArgument(0);
                    callback.accept(mock(TransactionStatus.class));
                    return null;
                })
                .when(transactionTemplate)
                .executeWithoutResult(any());

        matchingEngine = new MatchingEngine(
                meterRegistry,
                APPLICATION_CLOCK,
                matchingCommandRepository,
                bookEntryRepository,
                tradeRepository,
                retryExecutor,
                transactionTemplate,
                applicationEventPublisher,
                symbolExecutor);
    }

    @Test
    void shouldScheduleEachPendingSymbolDuringRecovery() {
        when(matchingCommandRepository.findDistinctPendingSymbols()).thenReturn(List.of("AAPL", "MSFT"));

        matchingEngine.matchAvailable();

        verify(symbolExecutor).submit(eq("AAPL"), any());
        verify(symbolExecutor).submit(eq("MSFT"), any());
        verifyNoInteractions(bookEntryRepository, tradeRepository, retryExecutor, transactionTemplate);
    }

    @Test
    void shouldScheduleQueuedSymbolForMatching() {
        matchingEngine.matchSecurity(new MatchingCommandQueued(SYMBOL));

        verify(symbolExecutor).submit(eq(SYMBOL), any());
        verifyNoInteractions(matchingCommandRepository, bookEntryRepository, tradeRepository, retryExecutor);
    }

    @Test
    void shouldDrainPendingCancelAndPersistItsProcessedTime() {
        MatchingCommandEntity cancel = cancelCommand();
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL))
                .thenReturn(Optional.of(cancel), Optional.empty());
        when(bookEntryRepository.findByOrderId(ORDER_ID)).thenReturn(Optional.<BookEntryEntity>empty());

        runScheduledWorker(SYMBOL);

        assertThat(cancel.getProcessedAt()).isEqualTo(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(matchingCommandRepository, times(2)).findPendingCommandBySymbol(SYMBOL);
        verify(matchingCommandRepository).save(cancel);
        verify(transactionTemplate, times(2)).executeWithoutResult(any());
        verify(applicationEventPublisher, never()).publishEvent(any());
    }

    @Test
    void shouldPublishRestedEventWhenGtcOrderRestsOnBook() {
        MatchingCommandEntity place = placeCommand(TimeInForce.GTC, 4L);
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL))
                .thenReturn(Optional.of(place), Optional.empty());
        when(bookEntryRepository.findCrossingSells(eq(SYMBOL), eq(15_000L), any()))
                .thenReturn(List.of());

        runScheduledWorker(SYMBOL);

        verify(applicationEventPublisher).publishEvent(new OrderRestedEvent(ORDER_ID));
    }

    @Test
    void shouldPublishCancelledEventForUnfilledIocQuantity() {
        MatchingCommandEntity place = placeCommand(TimeInForce.IOC, 4L);
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL))
                .thenReturn(Optional.of(place), Optional.empty());
        when(bookEntryRepository.findCrossingSells(eq(SYMBOL), eq(15_000L), any()))
                .thenReturn(List.of());

        runScheduledWorker(SYMBOL);

        verify(applicationEventPublisher).publishEvent(new OrderCancelledEvent(ORDER_ID, SYMBOL, 4L));
    }

    @Test
    void shouldPublishTradeExecutedEventUsingPersistedFillAndMakerPrice() {
        MatchingCommandEntity place = placeCommand(TimeInForce.IOC, 3L);
        BookEntryEntity maker = new BookEntryEntity();
        maker.setOrderId(MAKER_ORDER_ID);
        maker.setUserId(MAKER_USER_ID);
        maker.setSymbol(SYMBOL);
        maker.setSide(Side.SELL);
        maker.setLimitPrice(14_900L);
        maker.setRemainingQuantity(5L);
        TradeEntity savedTrade = mock(TradeEntity.class);
        OffsetDateTime tradeCreatedAt = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL))
                .thenReturn(Optional.of(place), Optional.empty());
        when(bookEntryRepository.findCrossingSells(eq(SYMBOL), eq(15_000L), any()))
                .thenReturn(List.of(maker));
        when(tradeRepository.sumFilledQuantity(ORDER_ID)).thenReturn(0L);
        when(tradeRepository.nextFillNo(ORDER_ID)).thenReturn(1L);
        when(tradeRepository.saveAndFlush(any(TradeEntity.class))).thenReturn(savedTrade);
        when(savedTrade.getId()).thenReturn(TRADE_ID);
        when(savedTrade.getFillNo()).thenReturn(1L);
        when(savedTrade.getCreatedAt()).thenReturn(tradeCreatedAt);

        runScheduledWorker(SYMBOL);

        verify(applicationEventPublisher)
                .publishEvent(new TradeExecutedEvent(
                        TRADE_ID, ORDER_ID, 1L, SYMBOL, ORDER_ID, MAKER_ORDER_ID, Side.BUY, 14_900L, 3L, NOW));
    }

    @Test
    void shouldPublishCancelledEventWithRemainingBookQuantity() {
        MatchingCommandEntity cancel = cancelCommand();
        BookEntryEntity restingOrder = new BookEntryEntity();
        restingOrder.setOrderId(ORDER_ID);
        restingOrder.setRemainingQuantity(7L);
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL))
                .thenReturn(Optional.of(cancel), Optional.empty());
        when(bookEntryRepository.findByOrderId(ORDER_ID)).thenReturn(Optional.of(restingOrder));

        runScheduledWorker(SYMBOL);

        verify(applicationEventPublisher).publishEvent(new OrderCancelledEvent(ORDER_ID, SYMBOL, 7L));
    }

    @Test
    void shouldStopDrainingAndRecordMetricWhenCommandProcessingFails() {
        MatchingCommandEntity cancel = cancelCommand();
        Counter failureCounter = mock(Counter.class);
        when(matchingCommandRepository.findPendingCommandBySymbol(SYMBOL)).thenReturn(Optional.of(cancel));
        when(bookEntryRepository.findByOrderId(ORDER_ID)).thenThrow(new IllegalStateException("database unavailable"));
        when(meterRegistry.counter("matching.worker.failures", "symbol", SYMBOL))
                .thenReturn(failureCounter);

        runScheduledWorker(SYMBOL);

        verify(matchingCommandRepository).findPendingCommandBySymbol(SYMBOL);
        verify(matchingCommandRepository, never()).save(cancel);
        verify(failureCounter).increment();
        assertThat(cancel.getProcessedAt()).isNull();
    }

    private MatchingCommandEntity cancelCommand() {
        MatchingCommandEntity command = new MatchingCommandEntity();
        command.setType(CommandType.CANCEL);
        command.setSymbol(SYMBOL);
        command.setOrderId(ORDER_ID);
        command.setUserId(UUID.randomUUID());
        return command;
    }

    private MatchingCommandEntity placeCommand(TimeInForce timeInForce, long quantity) {
        MatchingCommandEntity command = new MatchingCommandEntity();
        command.setType(CommandType.PLACE);
        command.setSymbol(SYMBOL);
        command.setOrderId(ORDER_ID);
        command.setUserId(TAKER_USER_ID);
        command.setTimeInForce(timeInForce);
        command.setSide(Side.BUY);
        command.setLimitPrice(15_000L);
        command.setQuantity(quantity);
        return command;
    }

    private void runScheduledWorker(String symbol) {
        doAnswer(invocation -> {
                    Consumer<String> task = invocation.getArgument(1);
                    task.accept(invocation.getArgument(0));
                    return null;
                })
                .when(symbolExecutor)
                .submit(eq(symbol), any());
        matchingEngine.matchSecurity(new MatchingCommandQueued(symbol));
    }
}
