package es.ugarrio.arqui.order.infrastructure.persistence.order.adapter;

import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.infrastructure.persistence.order.entity.OrderEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.order.mapper.OrderPersistenceMapper;
import es.ugarrio.arqui.order.infrastructure.persistence.order.repository.SpringDataOrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter de persistencia del agregado Order (implementa el port {@code OrderRepository}).
 * Spring Data JDBC con optimistic locking (@Version): la versión viaja CON el agregado (la
 * que se leyó en findById), no se relee de BD en el save — así una edición concurrente
 * perdedora choca contra @Version y lanza OptimisticLockingFailureException. Tras el save,
 * se sincroniza la versión del agregado con la que devolvió Spring Data (token de concurrencia).
 */
@Repository
public class JdbcOrderRepository implements OrderRepository {

    private final SpringDataOrderRepository springDataRepository;

    public JdbcOrderRepository(SpringDataOrderRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public Order save(Order order) {
        var saved = springDataRepository.save(OrderPersistenceMapper.toEntity(order));
        // Sincroniza el token de concurrencia en el agregado en memoria (saves posteriores en
        // la misma tx harán UPDATE con la versión correcta). No es lógica de negocio.
        order.applyPersistedVersion(saved.version());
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
    public List<Order> findPageByStatus(String statusToken, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        var entities = statusToken == null
                ? springDataRepository.findAll(pageable)
                : springDataRepository.findByStatus(statusToken, pageable);
        return entities.getContent().stream().map(OrderPersistenceMapper::toDomain).toList();
    }

    @Override
    public long countByStatus(String statusToken) {
        return statusToken == null
                ? springDataRepository.count()
                : springDataRepository.countByStatus(statusToken);
    }

    @Override
    public List<OrderId> findDueForExpiration(Instant now, int limit) {
        return springDataRepository.findDueForExpiration(now, limit).stream()
                .map(OrderId::of)
                .toList();
    }
}
