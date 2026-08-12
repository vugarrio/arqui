package es.ugarrio.arqui.billing.infrastructure.persistence.entity;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;

/** Desglose de IVA anidado; PK real (invoice_id, rate_pct) — Set, sin keyColumn. */
@Table("invoice_tax_line")
public record InvoiceTaxLineEntity(
        @Column("rate_pct") BigDecimal ratePct,
        BigDecimal base,
        BigDecimal tax) {
}
