package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

import java.math.BigDecimal;

/**
 * Importe con moneda explícita. Admite cero (cuota de IVA al 0 % es legítima); donde el
 * negocio exige positivo (total de la factura) lo impone quien lo usa con {@link #isPositive()}.
 *
 * Sin whitelist de monedas a propósito (a diferencia del Money de order-ms): billing copia
 * literalmente lo que dice el evento (I-4) — la política de moneda es de order-ms, no de aquí.
 */
public record Money(BigDecimal amount, String currency) {

    public Money {
        if (amount == null) {
            throw new InvalidInvoiceDataException("El importe es obligatorio");
        }
        if (amount.signum() < 0) {
            throw new InvalidInvoiceDataException("El importe no puede ser negativo: " + amount);
        }
        if (amount.scale() > 2) {
            throw new InvalidInvoiceDataException("El importe no admite más de 2 decimales: " + amount);
        }
        if (currency == null || currency.length() != 3) {
            throw new InvalidInvoiceDataException("Moneda inválida: " + currency);
        }
    }

    public static Money of(BigDecimal amount, String currency) {
        return new Money(amount, currency);
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }
}
