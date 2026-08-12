package es.ugarrio.arqui.product.infrastructure.persistence.entity;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Vigencia de precio dentro del agregado. Sin id propio: su identidad es local al agregado
 * (product_id + seq, el índice de la lista mantenido por Spring Data JDBC en keyColumn).
 * vigente_hasta NULL = vigencia actual.
 */
@Table("product_price_history")
public record PricePeriodEntity(
        @Column("importe") BigDecimal amount,
        @Column("moneda") String currency,
        @Column("vigente_desde") Instant validFrom,
        @Column("vigente_hasta") Instant validTo,
        @Column("motivo") String reason,
        @Column("cambiado_por") String changedBy) {
}
