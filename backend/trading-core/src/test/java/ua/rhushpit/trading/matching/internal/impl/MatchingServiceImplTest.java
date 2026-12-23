package ua.rhushpit.trading.matching.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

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
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

@ExtendWith(MockitoExtension.class)
class MatchingServiceImplTest {

    private static final String AAPL = "AAPL";

    @Mock
    private MatchingCommandRepository matchingCommandRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private MatchingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MatchingServiceImpl(
                matchingCommandRepository, new MatchingCommandMapper(), applicationEventPublisher);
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
    void shouldThrowUnsupportedOperationExceptionOnEnqueueCancel() {
        CancelOrderCommand command = new CancelOrderCommand(UUID.randomUUID(), UUID.randomUUID(), AAPL);

        assertThatThrownBy(() -> service.enqueueCancel(command)).isInstanceOf(UnsupportedOperationException.class);
    }
}
