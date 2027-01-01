package ua.rhushpit.trading.orders.internal.data.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;

@Component
public class OrderSpecifications {
    public record OrderFilter(UUID userId, List<OrderStatus> statuses, UUID cursor) {}

    public Specification<OrderEntity> byFilter(OrderFilter filter) {
        return Stream.of(
                        Optional.of(belongsToUser(filter.userId())),
                        hasStatusIn(filter.statuses()),
                        idLessThan(filter.cursor()))
                .flatMap(Optional::stream)
                .reduce(Specification::and)
                .orElseThrow();
    }

    private Specification<OrderEntity> belongsToUser(UUID userId) {
        return (root, _, cb) -> cb.equal(root.get("userId"), userId);
    }

    private Optional<Specification<OrderEntity>> hasStatusIn(List<OrderStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of((root, _, _) -> root.get("status").in(statuses));
    }

    private Optional<Specification<OrderEntity>> idLessThan(UUID cursor) {
        if (cursor == null) {
            return Optional.empty();
        }
        return Optional.of((root, _, cb) -> cb.lessThan(root.get("id"), cursor));
    }
}
