package com.arqui.order.infrastructure.persistence.stock.adapter;

import com.arqui.order.application.port.out.persistence.StockItemRepository;
import com.arqui.order.domain.stock.StockItem;
import com.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import com.arqui.order.infrastructure.persistence.stock.mapper.StockItemPersistenceMapper;
import com.arqui.order.infrastructure.persistence.stock.repository.SpringDataStockItemRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;

/**
 * Adapter de persistencia del agregado StockItem (implementa {@code StockItemRepository}).
 *
 * Lock pesimista (decisión 5, I-7): {@code SELECT product_id ... FOR UPDATE} bloquea las
 * filas raíz de stock_item; después se carga el agregado COMPLETO con findById (para poblar
 * las reservas anidadas, que un @Query propio no traería). Los locks se adquieren en orden
 * ASCENDENTE de productId (la query ordena) → dos checkouts con productos cruzados no se
 * interbloquean. El caso de uso ya pasa los ids ordenados; aquí se garantiza de nuevo.
 */
@Repository
public class JdbcStockItemRepository implements StockItemRepository {

    private final SpringDataStockItemRepository springDataRepository;
    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final Clock clock;

    public JdbcStockItemRepository(SpringDataStockItemRepository springDataRepository,
                                   NamedParameterJdbcTemplate jdbcTemplate,
                                   Clock clock) {
        this.springDataRepository = springDataRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public StockItem save(StockItem item) {
        // La versión viaja con el agregado (la leída en findByIdLocking/findById), no se relee.
        var entity = StockItemPersistenceMapper.toEntity(item, clock.instant());
        var saved = springDataRepository.save(entity);
        // Sincroniza el token de concurrencia por consistencia (saves posteriores en la misma tx).
        item.applyPersistedVersion(saved.version());
        return StockItemPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<StockItem> findById(UUID productId) {
        return springDataRepository.findById(productId).map(StockItemPersistenceMapper::toDomain);
    }

    @Override
    public List<StockItem> findByIdsLocking(Collection<UUID> productIds) {
        requireActiveTransaction("findByIdsLocking");
        if (productIds.isEmpty()) {
            return List.of();
        }
        var sortedIds = productIds.stream().sorted().toList();
        // Adquiere los locks en orden ascendente (anti-deadlock); solo bloquea las raíces.
        jdbcTemplate.queryForList(
                "SELECT product_id FROM stock_item WHERE product_id IN (:ids) ORDER BY product_id FOR UPDATE",
                new MapSqlParameterSource("ids", sortedIds), UUID.class);
        // Carga los agregados completos (reservas anidadas incluidas) preservando el orden.
        var byId = StreamSupport.stream(springDataRepository.findAllById(sortedIds).spliterator(), false)
                .collect(java.util.stream.Collectors.toMap(StockItemEntity::productId, e -> e));
        return sortedIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .map(StockItemPersistenceMapper::toDomain)
                .toList();
    }

    @Override
    public List<StockItem> findByIds(Collection<UUID> productIds) {
        // Lectura batch SIN lock (consulta del backoffice): findAllById hidrata el agregado
        // completo (reservas incluidas), necesario para calcular available = onHand − reservas.
        return StreamSupport.stream(springDataRepository.findAllById(productIds).spliterator(), false)
                .map(StockItemPersistenceMapper::toDomain)
                .toList();
    }

    @Override
    public Optional<StockItem> findByIdLocking(UUID productId) {
        requireActiveTransaction("findByIdLocking");
        var locked = jdbcTemplate.queryForList(
                "SELECT product_id FROM stock_item WHERE product_id = :id FOR UPDATE",
                new MapSqlParameterSource("id", productId), UUID.class);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        return springDataRepository.findById(productId).map(StockItemPersistenceMapper::toDomain);
    }

    /**
     * Sin transacción activa el FOR UPDATE libera el lock al terminar la sentencia y dos
     * checkouts concurrentes leen el mismo stock: falla como sobreventa intermitente, no
     * como una excepción en el momento y lugar del error (D-4).
     */
    private static void requireActiveTransaction(String method) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    method + " exige una transacción activa: el FOR UPDATE no serializa nada sin ella");
        }
    }
}
