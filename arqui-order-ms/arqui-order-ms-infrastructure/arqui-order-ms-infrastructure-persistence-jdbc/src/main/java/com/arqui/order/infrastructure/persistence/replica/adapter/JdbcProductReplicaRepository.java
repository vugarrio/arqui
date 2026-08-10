package com.arqui.order.infrastructure.persistence.replica.adapter;

import com.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import com.arqui.order.domain.replica.ProductReplica;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.ProductType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read model producto/precio. Lecturas: carrito y checkout — el tax_rate_pct se resuelve
 * con LEFT JOIN a md_tax_rate en cada SELECT (no se guarda en la fila). Escrituras: SOLO
 * el consumidor de arqui.product.events (UC-11), con upsert idempotente.
 *
 * last_event_at protege ante reordenamientos: un evento más viejo que el último aplicado
 * (occurredOn menor) no pisa un snapshot más nuevo.
 */
@Repository
public class JdbcProductReplicaRepository implements ProductReplicaRepository {

    private static final String CURRENCY = "EUR";

    private static final String SELECT_BASE = """
            SELECT r.product_id, r.sku, r.name, r.type, r.price_amount, r.price_currency,
                   r.tax_rate_id, t.pct AS tax_rate_pct, r.main_image_url, r.digital_asset_ref, r.purchasable
            FROM product_replica r
            LEFT JOIN md_tax_rate t ON t.id = r.tax_rate_id
            """;

    private static final String UPSERT_SQL = """
            INSERT INTO product_replica (product_id, sku, name, type, price_amount, price_currency,
                    tax_rate_id, main_image_url, digital_asset_ref, purchasable, discontinued_at, last_event_at)
            VALUES (:productId, :sku, :name, :type, :priceAmount, :priceCurrency,
                    :taxRateId, :mainImageUrl, :digitalAssetRef, :purchasable, NULL, :lastEventAt)
            ON CONFLICT (product_id) DO UPDATE SET
                    sku = EXCLUDED.sku, name = EXCLUDED.name, type = EXCLUDED.type,
                    price_amount = EXCLUDED.price_amount, price_currency = EXCLUDED.price_currency,
                    tax_rate_id = EXCLUDED.tax_rate_id, main_image_url = EXCLUDED.main_image_url,
                    digital_asset_ref = EXCLUDED.digital_asset_ref, purchasable = EXCLUDED.purchasable,
                    discontinued_at = NULL, last_event_at = EXCLUDED.last_event_at
            WHERE product_replica.last_event_at IS NULL OR product_replica.last_event_at <= EXCLUDED.last_event_at
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcProductReplicaRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<ProductReplica> findById(UUID productId) {
        var rows = jdbcTemplate.query(SELECT_BASE + " WHERE r.product_id = :id",
                new MapSqlParameterSource("id", productId), rowMapper());
        return rows.stream().findFirst();
    }

    @Override
    public List<ProductReplica> findByIds(Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.query(SELECT_BASE + " WHERE r.product_id IN (:ids)",
                new MapSqlParameterSource("ids", productIds), rowMapper());
    }

    @Override
    public void upsert(ProductReplica replica, Instant lastEventAt) {
        jdbcTemplate.update(UPSERT_SQL, new MapSqlParameterSource()
                .addValue("productId", replica.productId())
                .addValue("sku", replica.sku())
                .addValue("name", replica.name())
                .addValue("type", replica.type().name())
                .addValue("priceAmount", replica.price().amount())
                .addValue("priceCurrency", replica.price().currency())
                .addValue("taxRateId", replica.taxRateId())
                .addValue("mainImageUrl", replica.mainImageUrl())
                .addValue("digitalAssetRef", replica.digitalAssetRef())
                .addValue("purchasable", replica.purchasable())
                .addValue("lastEventAt", Timestamp.from(lastEventAt)));
    }

    @Override
    public void updatePrice(UUID productId, Money newPrice, Instant lastEventAt) {
        jdbcTemplate.update("""
                UPDATE product_replica
                SET price_amount = :amount, price_currency = :currency, last_event_at = :lastEventAt
                WHERE product_id = :id AND (last_event_at IS NULL OR last_event_at <= :lastEventAt)
                """, new MapSqlParameterSource()
                .addValue("amount", newPrice.amount())
                .addValue("currency", newPrice.currency())
                .addValue("lastEventAt", Timestamp.from(lastEventAt))
                .addValue("id", productId));
    }

    @Override
    public void markDiscontinued(UUID productId, Instant lastEventAt) {
        jdbcTemplate.update("""
                UPDATE product_replica
                SET purchasable = false, discontinued_at = :lastEventAt, last_event_at = :lastEventAt
                WHERE product_id = :id AND (last_event_at IS NULL OR last_event_at <= :lastEventAt)
                """, new MapSqlParameterSource()
                .addValue("lastEventAt", Timestamp.from(lastEventAt))
                .addValue("id", productId));
    }

    private RowMapper<ProductReplica> rowMapper() {
        return (rs, _) -> new ProductReplica(
                rs.getObject("product_id", UUID.class),
                rs.getString("sku"),
                rs.getString("name"),
                ProductType.valueOf(rs.getString("type")),
                Money.of(rs.getBigDecimal("price_amount"),
                        rs.getString("price_currency") != null ? rs.getString("price_currency") : CURRENCY),
                rs.getString("tax_rate_id"),
                rs.getBigDecimal("tax_rate_pct"),
                rs.getString("main_image_url"),
                rs.getString("digital_asset_ref"),
                rs.getBoolean("purchasable"));
    }
}
