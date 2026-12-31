package ua.rhushpit.trading.orders.internal.data.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.orders.internal.data.entity.OrderEntity;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {
    Optional<OrderEntity> findByClientOrderIdAndUserId(String clientOrderId, UUID userId);

    Optional<OrderEntity> findByIdAndUserId(UUID id, UUID userId);

    List<OrderEntity> findByUserIdOrderByIdDesc(UUID userId, Pageable pageable);

    List<OrderEntity> findByUserIdAndIdLessThanOrderByIdDesc(UUID userId, UUID cursor, Pageable pageable);
}
