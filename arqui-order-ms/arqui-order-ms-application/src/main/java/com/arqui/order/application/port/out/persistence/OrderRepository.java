package com.arqui.order.application.port.out.persistence;

import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter: JdbcOrderRepository (Spring Data JDBC, optimistic locking con @Version). */
public interface OrderRepository {

    Order save(Order order);

    Optional<Order> findById(OrderId id);

    /** I-14: resolución de la clave de idempotencia — unique (user_id, idempotency_key) en BD. */
    Optional<Order> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    /** UC-09: más recientes primero. */
    List<Order> findByUserId(UUID userId);

    /**
     * UC-08: PENDING_PAYMENT con expires_at &lt;= now. Índice parcial en BD
     * (WHERE status = 'PENDING_PAYMENT'). Sin lock: la idempotencia de ExpireOrderUseCase
     * absorbe candidatos duplicados entre instancias.
     */
    List<OrderId> findDueForExpiration(Instant now, int limit);
}
