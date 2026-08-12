package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

import java.math.BigDecimal;

/**
 * Espejo del bloque OPCIONAL {@code discount} de OrderPaid v2 (I-4): con v1 o pedido sin
 * cupón, la factura simplemente no lo lleva. El total de la factura ya viaja NETO del
 * descuento — este snapshot solo lo explica.
 */
public record DiscountSnapshot(String code, Type type, BigDecimal value, Money amount) {

    /** Los dos tipos del Published Language de order-ms (order-paid.v2.schema.json). */
    public enum Type { PERCENT, FIXED_AMOUNT }

    public DiscountSnapshot {
        if (code == null || code.isBlank()) {
            throw new InvalidInvoiceDataException("El descuento requiere código de cupón");
        }
        if (type == null) {
            throw new InvalidInvoiceDataException("El descuento requiere tipo");
        }
        if (value == null || value.signum() <= 0) {
            throw new InvalidInvoiceDataException("El valor del descuento debe ser positivo: " + value);
        }
        if (amount == null) {
            throw new InvalidInvoiceDataException("El descuento requiere importe");
        }
    }
}
