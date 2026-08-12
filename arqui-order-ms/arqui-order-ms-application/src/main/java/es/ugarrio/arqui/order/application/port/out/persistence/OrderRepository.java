package es.ugarrio.arqui.order.application.port.out.persistence;

import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;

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
     * Backoffice (fase 4): página cross-usuario, más recientes primero. Paginación en BD —
     * a diferencia de findByUserId, este listado crece sin límite. statusToken null = todos.
     */
    List<Order> findPageByStatus(String statusToken, int page, int size);

    /** Backoffice (fase 4): total para la paginación. statusToken null = todos. */
    long countByStatus(String statusToken);

    /**
     * UC-08: PENDING_PAYMENT con expires_at &lt;= now. Índice parcial en BD
     * (WHERE status = 'PENDING_PAYMENT'). Sin lock: la idempotencia de ExpireOrderUseCase
     * absorbe candidatos duplicados entre instancias.
     */
    List<OrderId> findDueForExpiration(Instant now, int limit);
}
