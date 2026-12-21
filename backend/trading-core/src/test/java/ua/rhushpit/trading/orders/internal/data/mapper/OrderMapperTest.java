package ua.rhushpit.trading.orders.internal.data.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderDetails;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

class OrderMapperTest {

    private final OrderMapper mapper = new OrderMapper();

    @Test
    void shouldMapEntityToDomainWithTimestamps() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        OffsetDateTime createdAt = OffsetDateTime.of(2026, 12, 21, 10, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime updatedAt = OffsetDateTime.of(2026, 12, 21, 10, 5, 0, 0, ZoneOffset.UTC);

        OrderEntity entity = new OrderEntity(orderId);
        entity.setClientOrderId("client-order-1");
        entity.setUserId(userId);
        entity.setType(OrderType.LIMIT);
        entity.setTimeInForce(TimeInForce.GTC);
        entity.setStatus(OrderStatus.PARTIALLY_FILLED);
        entity.setSymbol("AAPL");
        entity.setSide(Side.BUY);
        entity.setLimitPrice(15_000L);
        entity.setQuantity(10L);
        entity.setFilledQuantity(4L);
        entity.setHeldAmount(151_000L);
        entity.setConsumedAmount(60_100L);
        ReflectionTestUtils.setField(entity, "createdAt", createdAt);
        entity.setUpdatedAt(updatedAt);

        OrderDetails details = mapper.toDomain(entity);

        assertThat(details.id()).isEqualTo(orderId);
        assertThat(details.clientOrderId()).isEqualTo("client-order-1");
        assertThat(details.userId()).isEqualTo(userId);
        assertThat(details.type()).isEqualTo(OrderType.LIMIT);
        assertThat(details.timeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(details.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(details.symbol()).isEqualTo("AAPL");
        assertThat(details.side()).isEqualTo(Side.BUY);
        assertThat(details.limitPrice()).isEqualTo(15_000L);
        assertThat(details.quantity()).isEqualTo(10L);
        assertThat(details.filledQuantity()).isEqualTo(4L);
        assertThat(details.heldAmount()).isEqualTo(151_000L);
        assertThat(details.consumedAmount()).isEqualTo(60_100L);
        assertThat(details.createdAt()).isEqualTo(Instant.parse("2026-12-21T10:00:00Z"));
        assertThat(details.updatedAt()).isEqualTo(Instant.parse("2026-12-21T10:05:00Z"));
    }

    @Test
    void shouldMapEntityToDomainWhenTimestampsAreNull() {
        UUID orderId = UUID.randomUUID();
        OrderEntity entity = new OrderEntity(orderId);
        entity.setClientOrderId("client-order-2");
        entity.setUserId(UUID.randomUUID());
        entity.setType(OrderType.LIMIT);
        entity.setTimeInForce(TimeInForce.IOC);
        entity.setStatus(OrderStatus.ACCEPTED);
        entity.setSymbol("MSFT");
        entity.setSide(Side.SELL);
        entity.setLimitPrice(40_000L);
        entity.setQuantity(5L);

        OrderDetails details = mapper.toDomain(entity);

        assertThat(details.id()).isEqualTo(orderId);
        assertThat(details.createdAt()).isNull();
        assertThat(details.updatedAt()).isNull();
    }

    @Test
    void shouldMapAcceptedEntityWithHeldAmount() {
        UUID orderId = UUID.randomUUID();
        PlatformUser user = new PlatformUser(UUID.randomUUID());
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-3", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        OrderEntity entity = mapper.toAcceptedEntity(orderId, request, user, 151_000L);

        assertThat(entity.getId()).isEqualTo(orderId);
        assertThat(entity.getClientOrderId()).isEqualTo("client-order-3");
        assertThat(entity.getUserId()).isEqualTo(user.id());
        assertThat(entity.getType()).isEqualTo(OrderType.LIMIT);
        assertThat(entity.getTimeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(entity.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(entity.getSymbol()).isEqualTo("AAPL");
        assertThat(entity.getSide()).isEqualTo(Side.BUY);
        assertThat(entity.getLimitPrice()).isEqualTo(15_000L);
        assertThat(entity.getQuantity()).isEqualTo(10L);
        assertThat(entity.getFilledQuantity()).isZero();
        assertThat(entity.getConsumedAmount()).isZero();
        assertThat(entity.getHeldAmount()).isEqualTo(151_000L);
    }

    @Test
    void shouldMapRejectedEntityWithZeroHeldAmount() {
        UUID orderId = UUID.randomUUID();
        PlatformUser user = new PlatformUser(UUID.randomUUID());
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-4", "NVDA", Side.SELL, OrderType.LIMIT, TimeInForce.IOC, 20L, 12_500L);

        OrderEntity entity = mapper.toRejectedEntity(orderId, request, user);

        assertThat(entity.getId()).isEqualTo(orderId);
        assertThat(entity.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(entity.getHeldAmount()).isZero();
        assertThat(entity.getFilledQuantity()).isZero();
        assertThat(entity.getConsumedAmount()).isZero();
    }

    @Test
    void shouldMapToPlaceOrderCommand() {
        UUID orderId = UUID.randomUUID();
        PlatformUser user = new PlatformUser(UUID.randomUUID());
        CreateOrderRequest request = new CreateOrderRequest(
                "client-order-5", "AAPL", Side.BUY, OrderType.LIMIT, TimeInForce.GTC, 10L, 15_000L);

        PlaceOrderCommand command = mapper.toPlaceCommand(orderId, request, user);

        assertThat(command)
                .isEqualTo(new PlaceOrderCommand(orderId, user.id(), "AAPL", TimeInForce.GTC, Side.BUY, 15_000L, 10L));
    }
}
