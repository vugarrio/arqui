package es.ugarrio.arqui.order.infrastructure.persistence.stock.adapter;

import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.domain.stock.StockItem;
import es.ugarrio.arqui.order.domain.stock.StockReservation;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.entity.StockReservationEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.mapper.StockItemPersistenceMapper;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.repository.SpringDataStockItemRepository;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Adapter de persistencia del agregado StockItem (implementa {@code StockItemRepository}).
 *
 * Lock pesimista (decisión 5, I-7): {@code SELECT product_id ... FOR UPDATE} bloquea las
 * filas raíz de stock_item; las reservas se cargan aparte con SQL directo (D-5: ya no son
 * {@code @MappedCollection}, findById por sí solo no las trae). Los locks se adquieren en
 * orden ASCENDENTE de productId (la query ordena) → dos checkouts con productos cruzados no
 * se interbloquean. El caso de uso ya pasa los ids ordenados; aquí se garantiza de nuevo.
 *
 * D-5: save() ya NO reescribe todas las reservas. La raíz (on_hand/version) se persiste con
 * un UPDATE de una fila (springDataRepository.save sobre la entidad plana); las reservas se
 * escriben con INSERT/UPDATE directo SOLO para las que el dominio marcó como modificadas
 * ({@link StockItem#pullReservationChanges()}) — una campaña con 3.000 reservas activas ya
 * no paga un DELETE+INSERT de las 3.000 por cada reserva nueva.
 */
@Repository
public class JdbcStockItemRepository implements StockItemRepository {

    private static final String SELECT_RESERVATIONS_SQL = """
            SELECT id, product_id, order_id, quantity, status, expires_at, resolved_at
            FROM stock_reservation
            WHERE product_id IN (:productIds)
            """;

    private static final String UPSERT_RESERVATION_SQL = """
            INSERT INTO stock_reservation (id, product_id, order_id, quantity, status, expires_at, resolved_at)
            VALUES (:id, :productId, :orderId, :quantity, :status, :expiresAt, :resolvedAt)
            ON CONFLICT (id) DO UPDATE SET
                status = EXCLUDED.status,
                expires_at = EXCLUDED.expires_at,
                resolved_at = EXCLUDED.resolved_at
            """;

    private static final RowMapper<StockReservationEntity> RESERVATION_ROW_MAPPER = (rs, rowNum) ->
            new StockReservationEntity(
                    rs.getObject("id", UUID.class),
                    rs.getObject("product_id", UUID.class),
                    rs.getObject("order_id", UUID.class),
                    rs.getInt("quantity"),
                    rs.getString("status"),
                    toInstant(rs.getTimestamp("expires_at")),
                    toInstant(rs.getTimestamp("resolved_at")));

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
        upsertReservations(item.productId(), item.pullReservationChanges());
        return item;
    }

    @Override
    public Optional<StockItem> findById(UUID productId) {
        return springDataRepository.findById(productId)
                .map(entity -> hydrate(entity, reservationsOf(productId, loadReservations(List.of(productId)))));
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
        // Carga las raíces preservando el orden y las reservas de todos los productos en un solo SELECT.
        var byId = StreamSupport.stream(springDataRepository.findAllById(sortedIds).spliterator(), false)
                .collect(Collectors.toMap(StockItemEntity::productId, e -> e));
        var reservationsByProduct = loadReservations(sortedIds);
        return sortedIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .map(entity -> hydrate(entity, reservationsOf(entity.productId(), reservationsByProduct)))
                .toList();
    }

    @Override
    public List<StockItem> findByIds(Collection<UUID> productIds) {
        // Lectura batch SIN lock (consulta del backoffice): hidrata raíz + reservas,
        // necesario para calcular available = onHand − reservas.
        var entities = StreamSupport.stream(springDataRepository.findAllById(productIds).spliterator(), false)
                .toList();
        var reservationsByProduct = loadReservations(productIds);
        return entities.stream()
                .map(entity -> hydrate(entity, reservationsOf(entity.productId(), reservationsByProduct)))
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
        return springDataRepository.findById(productId)
                .map(entity -> hydrate(entity, reservationsOf(productId, loadReservations(List.of(productId)))));
    }

    private StockItem hydrate(StockItemEntity entity, List<StockReservationEntity> reservations) {
        return StockItemPersistenceMapper.toDomain(entity, reservations);
    }

    private Map<UUID, List<StockReservationEntity>> loadReservations(Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        var rows = jdbcTemplate.query(SELECT_RESERVATIONS_SQL,
                new MapSqlParameterSource("productIds", productIds), RESERVATION_ROW_MAPPER);
        return rows.stream().collect(Collectors.groupingBy(StockReservationEntity::productId));
    }

    private static List<StockReservationEntity> reservationsOf(UUID productId,
                                                                Map<UUID, List<StockReservationEntity>> byProduct) {
        return byProduct.getOrDefault(productId, List.of());
    }

    private void upsertReservations(UUID productId, List<StockReservation> changes) {
        if (changes.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = changes.stream()
                .map(r -> StockItemPersistenceMapper.toEntity(r, productId))
                .map(e -> new MapSqlParameterSource()
                        .addValue("id", e.id())
                        .addValue("productId", e.productId())
                        .addValue("orderId", e.orderId())
                        .addValue("quantity", e.quantity())
                        .addValue("status", e.status())
                        .addValue("expiresAt", e.expiresAt() == null ? null : Timestamp.from(e.expiresAt()))
                        .addValue("resolvedAt", e.resolvedAt() == null ? null : Timestamp.from(e.resolvedAt())))
                .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(UPSERT_RESERVATION_SQL, batch);
    }

    private static java.time.Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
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
