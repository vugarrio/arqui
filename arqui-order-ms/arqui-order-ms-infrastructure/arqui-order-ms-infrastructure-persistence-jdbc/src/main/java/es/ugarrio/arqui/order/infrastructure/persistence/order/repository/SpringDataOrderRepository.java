package es.ugarrio.arqui.order.infrastructure.persistence.order.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.order.entity.OrderEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio interno de Spring Data JDBC del agregado Order. NO es el port: el port
 * {@code OrderRepository} vive en application y lo implementa {@code JdbcOrderRepository}.
 */
public interface SpringDataOrderRepository
        extends CrudRepository<OrderEntity, UUID>, PagingAndSortingRepository<OrderEntity, UUID> {

    Optional<OrderEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    List<OrderEntity> findByUserIdOrderByIdDesc(UUID userId);

    /**
     * Backoffice: página filtrada por estado. Derived query a propósito — un @Query a mano
     * no hidrataría la colección anidada de líneas (limitación de Spring Data JDBC).
     */
    Page<OrderEntity> findByStatus(String status, Pageable pageable);

    long countByStatus(String status);

    /**
     * UC-08: candidatos a expirar. Índice parcial WHERE status='PENDING_PAYMENT' lo hace
     * barato. Solo ids: la expiración recarga cada pedido en su propia transacción.
     */
    @Query("SELECT id FROM orders WHERE status = 'PENDING_PAYMENT' AND expires_at <= :now "
            + "ORDER BY expires_at LIMIT :max")
    List<UUID> findDueForExpiration(@Param("now") Instant now, @Param("max") int max);
}
