package ua.rhushpit.trading.orders.internal.data.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID>, JpaSpecificationExecutor<OrderEntity> {
    Optional<OrderEntity> findByClientOrderIdAndUserId(String clientOrderId, UUID userId);

    Optional<OrderEntity> findByIdAndUserId(UUID id, UUID userId);

    default List<OrderEntity> findCursorPage(Specification<OrderEntity> spec, int fetchLimit) {
        return findBy(
                spec,
                q -> q.sortBy(Sort.by(Sort.Direction.DESC, "id"))
                        .limit(fetchLimit)
                        .all());
    }
}
