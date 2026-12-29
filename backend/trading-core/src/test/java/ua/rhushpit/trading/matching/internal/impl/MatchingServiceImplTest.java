package ua.rhushpit.trading.matching.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import ua.rhushpit.trading.matching.CancelOrderCommand;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.data.mapper.MatchingCommandMapper;
import ua.rhushpit.trading.matching.internal.data.repository.MatchingCommandRepository;
import ua.rhushpit.trading.matching.internal.event.MatchingCommandQueued;
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.shared.data.AdvisoryLockManager;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

@ExtendWith(MockitoExtension.class)
class MatchingServiceImplTest {

    private static final String AAPL = "AAPL";

    @Mock
    private MatchingCommandRepository matchingCommandRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private AdvisoryLockManager advisoryLockManager;

    private MatchingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MatchingServiceImpl(
                matchingCommandRepository, new MatchingCommandMapper(), applicationEventPublisher, advisoryLockManager);
    }

    @Test
    void shouldMapSavePlaceOrderCommandAndPublishEvent() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PlaceOrderCommand command =
                new PlaceOrderCommand(orderId, userId, AAPL, TimeInForce.GTC, Side.BUY, 15_000L, 10L);

        service.enqueuePlace(command);

        ArgumentCaptor<MatchingCommandEntity> captor = ArgumentCaptor.forClass(MatchingCommandEntity.class);
        verify(matchingCommandRepository).save(captor.capture());
        verify(applicationEventPublisher).publishEvent(eq(new MatchingCommandQueued(AAPL)));

        MatchingCommandEntity savedEntity = captor.getValue();
        assertThat(savedEntity.getType()).isEqualTo(CommandType.PLACE);
        assertThat(savedEntity.getOrderId()).isEqualTo(orderId);
        assertThat(savedEntity.getUserId()).isEqualTo(userId);
        assertThat(savedEntity.getSymbol()).isEqualTo(AAPL);
        assertThat(savedEntity.getTimeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(savedEntity.getSide()).isEqualTo(Side.BUY);
        assertThat(savedEntity.getLimitPrice()).isEqualTo(15_000L);
        assertThat(savedEntity.getQuantity()).isEqualTo(10L);
        assertThat(savedEntity.getProcessedAt()).isNull();
    }

    @Test
    void shouldMapSaveCancelOrderCommandAndPublishEvent() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CancelOrderCommand command = new CancelOrderCommand(orderId, userId, AAPL);

        service.enqueueCancel(command);

        ArgumentCaptor<MatchingCommandEntity> captor = ArgumentCaptor.forClass(MatchingCommandEntity.class);
        verify(matchingCommandRepository).save(captor.capture());
        verify(applicationEventPublisher).publishEvent(eq(new MatchingCommandQueued(AAPL)));

        MatchingCommandEntity savedEntity = captor.getValue();
        assertThat(savedEntity.getType()).isEqualTo(CommandType.CANCEL);
        assertThat(savedEntity.getOrderId()).isEqualTo(orderId);
        assertThat(savedEntity.getUserId()).isEqualTo(userId);
        assertThat(savedEntity.getSymbol()).isEqualTo(AAPL);
        assertThat(savedEntity.getTimeInForce()).isNull();
        assertThat(savedEntity.getSide()).isNull();
        assertThat(savedEntity.getLimitPrice()).isNull();
        assertThat(savedEntity.getQuantity()).isNull();
        assertThat(savedEntity.getProcessedAt()).isNull();
    }

    @Test
    void shouldNotSaveOrPublishWhenCancelIsAlreadyEnqueued() {
        UUID orderId = UUID.randomUUID();
        when(matchingCommandRepository.existsByOrderIdAndType(orderId, CommandType.CANCEL))
                .thenReturn(true);

        service.enqueueCancel(new CancelOrderCommand(orderId, UUID.randomUUID(), AAPL));

        verify(matchingCommandRepository, never()).save(any());
        verifyNoInteractions(applicationEventPublisher);
    }
}
