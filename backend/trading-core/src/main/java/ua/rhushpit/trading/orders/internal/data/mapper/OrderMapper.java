package ua.rhushpit.trading.orders.internal.data.mapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;
import ua.rhushpit.trading.shared.model.PlatformUser;

@Component
public class OrderMapper {

    public OrderDetails toDomain(OrderEntity entity) {
        return OrderDetails.builder()
                .id(entity.getId())
                .clientOrderId(entity.getClientOrderId())
                .userId(entity.getUserId())
                .type(entity.getType())
                .timeInForce(entity.getTimeInForce())
                .status(entity.getStatus())
                .symbol(entity.getSymbol())
                .side(entity.getSide())
                .limitPrice(entity.getLimitPrice())
                .filledQuantity(entity.getFilledQuantity())
                .heldAmount(entity.getHeldAmount())
                .consumedAmount(entity.getConsumedAmount())
                .quantity(entity.getQuantity())
                .createdAt(toInstant(entity.getCreatedAt()))
                .updatedAt(toInstant(entity.getUpdatedAt()))
                .build();
    }

    public OrderEntity toAcceptedEntity(UUID orderId, CreateOrderRequest request, PlatformUser user, long heldAmount) {
        return buildEntity(orderId, request, user, OrderStatus.ACCEPTED, heldAmount);
    }

    public OrderEntity toRejectedEntity(UUID orderId, CreateOrderRequest request, PlatformUser user) {
        return buildEntity(orderId, request, user, OrderStatus.REJECTED, 0L);
    }

    public PlaceOrderCommand toPlaceCommand(UUID orderId, CreateOrderRequest request, PlatformUser user) {
        return new PlaceOrderCommand(
                orderId,
                user.id(),
                request.symbol(),
                request.timeInForce(),
                request.side(),
                request.limitPrice(),
                request.quantity());
    }

    private OrderEntity buildEntity(
            UUID orderId, CreateOrderRequest request, PlatformUser user, OrderStatus status, long heldAmount) {
        OrderEntity entity = new OrderEntity(orderId);
        entity.setClientOrderId(request.clientOrderId());
        entity.setUserId(user.id());
        entity.setType(request.orderType());
        entity.setTimeInForce(request.timeInForce());
        entity.setStatus(status);
        entity.setSymbol(request.symbol());
        entity.setSide(request.side());
        entity.setLimitPrice(request.limitPrice());
        entity.setQuantity(request.quantity());
        entity.setFilledQuantity(0L);
        entity.setConsumedAmount(0L);
        entity.setHeldAmount(heldAmount);
        return entity;
    }

    private Instant toInstant(OffsetDateTime offsetDateTime) {
        return offsetDateTime != null ? offsetDateTime.toInstant() : null;
    }
}
