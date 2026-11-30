package es.ugarrio.arqui.order.infrastructure.persistence.replica.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Read model producto/precio (event-carried state transfer). Lo escribe SOLO el consumidor
 * de arqui.product.events. tax_rate_id es referencia lógica; tax_rate_pct se resuelve con
 * join a md_tax_rate al leer (no se guarda aquí). last_event_at = occurredOn del último
 * evento aplicado (defensa ante reordenamientos entre particiones distintas).
 */
@Table("product_replica")
public record ProductReplicaEntity(
        @Id UUID productId,
        String sku,
        @Column("name") String name,
        String type,
        @Column("price_amount") BigDecimal priceAmount,
        @Column("price_currency") String priceCurrency,
        @Column("tax_rate_id") String taxRateId,
        @Column("main_image_url") String mainImageUrl,
        @Column("digital_asset_ref") String digitalAssetRef,
        boolean purchasable,
        @Column("discontinued_at") Instant discontinuedAt,
        @Column("last_event_at") Instant lastEventAt) {
}
