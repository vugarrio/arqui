package es.ugarrio.arqui.notification.persistence.repository;

import es.ugarrio.arqui.notification.persistence.entity.NotificationEntity;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Repositorio Spring Data JDBC para NotificationEntity.
 *
 * Las consultas con filtros opcionales se implementan con @Query nativa
 * ya que Spring Data JDBC no soporta Specification como JPA.
 * Para filtros complejos en produccion se recomienda QueryDSL o jOOQ.
 */
@Repository
public interface SpringDataNotificationRepository extends CrudRepository<NotificationEntity, UUID> {

    @Query("""
            SELECT * FROM notifications
            WHERE user_id = :userId
              AND (:channel IS NULL OR channel = :channel)
              AND (:status IS NULL OR status = :status)
            ORDER BY created_at DESC
            LIMIT :size OFFSET :offset
            """)
    List<NotificationEntity> findByUserIdWithFilters(
            @Param("userId") UUID userId,
            @Param("channel") String channel,
            @Param("status") String status,
            @Param("size") int size,
            @Param("offset") int offset);

    @Query("""
            SELECT COUNT(*) FROM notifications
            WHERE user_id = :userId
              AND (:channel IS NULL OR channel = :channel)
              AND (:status IS NULL OR status = :status)
            """)
    long countByUserIdWithFilters(
            @Param("userId") UUID userId,
            @Param("channel") String channel,
            @Param("status") String status);
}
