package es.ugarrio.arqui.billing.infrastructure.persistence.entity;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Línea anidada del agregado; line_no es el keyColumn de la lista (índice, no campo). */
@Table("invoice_line")
public record InvoiceLineEntity(
        @Column("product_id") UUID productId,
        String sku,
        String name,
        int quantity,
        @Column("unit_price") BigDecimal unitPrice) {
}
