package es.ugarrio.arqui.billing.infrastructure.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Raíz del agregado en persistencia (Spring Data JDBC): invoice + invoice_line +
 * invoice_tax_line se cargan/salvan juntos. SIN @Version a propósito: el agregado es
 * insert-only (I-3), no hay escrituras concurrentes sobre una factura — por eso el
 * adapter inserta con JdbcAggregateTemplate.insert(), nunca save() (que haría update).
 *
 * La moneda vive UNA vez en la cabecera (moneda única por factura, invariante de issue()).
 */
@Table("invoice")
public record InvoiceEntity(
        @Id UUID id,
        String series,
        @Column("number") long number,
        @Column("order_id") UUID orderId,
        @Column("user_id") UUID userId,
        @Column("issued_at") Instant issuedAt,
        @Column("paid_at") Instant paidAt,
        String currency,
        BigDecimal total,
        @Column("tax_total") BigDecimal taxTotal,
        @Column("discount_code") String discountCode,
        @Column("discount_type") String discountType,
        @Column("discount_value") BigDecimal discountValue,
        @Column("discount_amount") BigDecimal discountAmount,
        @Column("seller_legal_name") String sellerLegalName,
        @Column("seller_tax_id") String sellerTaxId,
        @Column("seller_address") String sellerAddress,
        @MappedCollection(idColumn = "invoice_id", keyColumn = "line_no") List<InvoiceLineEntity> lines,
        @MappedCollection(idColumn = "invoice_id") Set<InvoiceTaxLineEntity> taxLines) {
}
