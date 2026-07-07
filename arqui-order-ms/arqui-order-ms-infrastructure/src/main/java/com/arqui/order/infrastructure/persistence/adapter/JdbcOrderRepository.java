package com.arqui.order.infrastructure.persistence.adapter;

import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;
import com.arqui.order.infrastructure.persistence.entity.OrderEntity;
import com.arqui.order.infrastructure.persistence.mapper.OrderPersistenceMapper;
import com.arqui.order.infrastructure.persistence.repository.SpringDataOrderRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter de persistencia del agregado Order (implementa el port {@code OrderRepository}).
 * Spring Data JDBC con optimistic locking (@Version): el dominio no arrastra la versión,
 * así que el adapter la recupera de BD antes de guardar (0 para un pedido nuevo) — el
 * mecanismo de @Version detecta la edición concurrente perdedora.
 */
@Repository
public class JdbcOrderRepository implements OrderRepository {

    private final SpringDataOrderRepository springDataRepository;
    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcOrderRepository(SpringDataOrderRepository springDataRepository,
                               NamedParameterJdbcTemplate jdbcTemplate) {
        this.springDataRepository = springDataRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Order save(Order order) {
        long version = currentVersion(order.id().value());
        var saved = springDataRepository.save(OrderPersistenceMapper.toEntity(order, version));
        return OrderPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<Order> findById(OrderId id) {
        return springDataRepository.findById(id.value()).map(OrderPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Order> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey) {
        return springDataRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .map(OrderPersistenceMapper::toDomain);
    }

    @Override
    public List<Order> findByUserId(UUID userId) {
        return springDataRepository.findByUserIdOrderByIdDesc(userId).stream()
                .map(OrderPersistenceMapper::toDomain)
                .toList();
    }

    @Override
    public List<OrderId> findDueForExpiration(Instant now, int limit) {
        return springDataRepository.findDueForExpiration(now, limit).stream()
                .map(OrderId::of)
                .toList();
    }

    /** Versión @Version actual en BD; 0 si el pedido aún no existe (inserción). */
    private long currentVersion(UUID id) {
        var versions = jdbcTemplate.queryForList(
                "SELECT version FROM orders WHERE id = :id",
                new MapSqlParameterSource("id", id),
                Long.class);
        return versions.isEmpty() ? 0L : versions.getFirst();
    }
}
