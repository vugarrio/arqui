package es.ugarrio.arqui.order.infrastructure.persistence.stock.adapter;

import es.ugarrio.arqui.order.application.port.out.persistence.StockMovementRepository;
import es.ugarrio.arqui.order.domain.stock.StockMovement;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;

/**
 * Libro de movimientos (I-11): solo INSERT, jamás UPDATE. Se escribe en la MISMA
 * transacción que el save del agregado StockItem (la abre el caso de uso). Los tokens de
 * tipo en BD (ENTRADA/VENTA/AJUSTE) traducen el enum del dominio (RECEIPT/SALE/ADJUSTMENT).
 *
 * El id viene del dominio ({@code StockMovementId}, UUIDv7) — este adapter ya no lo genera
 * (D-10, §9.1). Sigue en NamedParameterJdbcTemplate por el batchUpdate: JdbcClient no lo
 * ofrece y convertirlo en N updates sería peor (excepción documentada en conventions.md).
 */
@Repository
public class JdbcStockMovementRepository implements StockMovementRepository {

    private static final String INSERT_SQL = """
            INSERT INTO stock_movement (id, product_id, type, quantity_delta, on_hand_after, reference, actor, created_at)
            VALUES (:id, :productId, :type, :quantityDelta, :onHandAfter, :reference, :actor, :createdAt)
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcStockMovementRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void record(List<StockMovement> movements) {
        if (movements.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = movements.stream()
                .map(m -> new MapSqlParameterSource()
                        .addValue("id", m.id().value())
                        .addValue("productId", m.productId())
                        .addValue("type", dbType(m))
                        .addValue("quantityDelta", m.quantityDelta())
                        .addValue("onHandAfter", m.onHandAfter())
                        .addValue("reference", m.reference())
                        .addValue("actor", m.actor())
                        .addValue("createdAt", Timestamp.from(m.occurredAt())))
                .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(INSERT_SQL, batch);
    }

    private static String dbType(StockMovement m) {
        return switch (m.type()) {
            case RECEIPT -> "ENTRADA";
            case SALE -> "VENTA";
            case ADJUSTMENT -> "AJUSTE";
        };
    }
}
