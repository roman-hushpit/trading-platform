package ua.rhushpit.trading.matching.internal.data.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.matching.CancelOrderCommand;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

class MatchingCommandMapperTest {

    private final MatchingCommandMapper mapper = new MatchingCommandMapper();

    @Test
    void shouldMapPlaceOrderCommandToEntity() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PlaceOrderCommand command =
                new PlaceOrderCommand(orderId, userId, "AAPL", TimeInForce.GTC, Side.BUY, 15_000L, 10L);

        MatchingCommandEntity entity = mapper.toEntity(command);

        assertThat(entity.getType()).isEqualTo(CommandType.PLACE);
        assertThat(entity.getOrderId()).isEqualTo(orderId);
        assertThat(entity.getUserId()).isEqualTo(userId);
        assertThat(entity.getSymbol()).isEqualTo("AAPL");
        assertThat(entity.getTimeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(entity.getSide()).isEqualTo(Side.BUY);
        assertThat(entity.getLimitPrice()).isEqualTo(15_000L);
        assertThat(entity.getQuantity()).isEqualTo(10L);
        assertThat(entity.getSequence()).isNull();
        assertThat(entity.getProcessedAt()).isNull();
    }

    @Test
    void shouldMapCancelOrderCommandToEntityWithNullPlaceFields() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CancelOrderCommand command = new CancelOrderCommand(orderId, userId, "AAPL");

        MatchingCommandEntity entity = mapper.toEntity(command);

        assertThat(entity.getType()).isEqualTo(CommandType.CANCEL);
        assertThat(entity.getOrderId()).isEqualTo(orderId);
        assertThat(entity.getUserId()).isEqualTo(userId);
        assertThat(entity.getSymbol()).isEqualTo("AAPL");
        assertThat(entity.getTimeInForce()).isNull();
        assertThat(entity.getSide()).isNull();
        assertThat(entity.getLimitPrice()).isNull();
        assertThat(entity.getQuantity()).isNull();
        assertThat(entity.getSequence()).isNull();
        assertThat(entity.getProcessedAt()).isNull();
    }
}
