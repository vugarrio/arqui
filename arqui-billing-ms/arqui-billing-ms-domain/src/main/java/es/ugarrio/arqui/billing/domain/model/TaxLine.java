package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

import java.math.BigDecimal;

/**
 * Desglose de IVA por tipo: espejo de taxBreakdown del evento (I-4). Billing NO recalcula
 * base ni cuota — la fuente de verdad del cálculo es order-ms.
 */
public record TaxLine(BigDecimal ratePct, Money base, Money tax) {

    public TaxLine {
        if (ratePct == null || ratePct.signum() < 0) {
            throw new InvalidInvoiceDataException("El tipo de IVA debe ser >= 0: " + ratePct);
        }
        if (base == null || tax == null) {
            throw new InvalidInvoiceDataException("El desglose de IVA requiere base y cuota");
        }
    }
}
