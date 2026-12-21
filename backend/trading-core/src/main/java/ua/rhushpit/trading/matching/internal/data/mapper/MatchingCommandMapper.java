package ua.rhushpit.trading.matching.internal.data.mapper;

import org.springframework.stereotype.Component;
import ua.rhushpit.trading.matching.CancelOrderCommand;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.model.CommandType;

@Component
public class MatchingCommandMapper {

    public MatchingCommandEntity toEntity(PlaceOrderCommand command) {
        MatchingCommandEntity entity = new MatchingCommandEntity();
        entity.setType(CommandType.PLACE);
        entity.setOrderId(command.orderId());
        entity.setUserId(command.userId());
        entity.setSymbol(command.symbol());
        entity.setTimeInForce(command.timeInForce());
        entity.setSide(command.side());
        entity.setLimitPrice(command.limitPrice());
        entity.setQuantity(command.quantity());
        return entity;
    }

    public MatchingCommandEntity toEntity(CancelOrderCommand command) {
        MatchingCommandEntity entity = new MatchingCommandEntity();
        entity.setType(CommandType.CANCEL);
        entity.setOrderId(command.orderId());
        entity.setUserId(command.userId());
        entity.setSymbol(command.symbol());
        return entity;
    }
}
