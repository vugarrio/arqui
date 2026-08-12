package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Precio de venta (PVP con IVA incluido, A-2). En este contexto Money ES el precio,
 * así que I-1 (importe &gt; 0, moneda soportada) vive en el compact constructor.
 * Fase 1: solo EUR (A-1) — la moneda es explícita para no cerrar la puerta.
 */
public record Money(BigDecimal amount, String currency) {

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of("EUR");

    public Money {
        if (amount == null) {
            throw new InvalidProductDataException("El importe del precio es obligatorio");
        }
        if (amount.signum() <= 0) {
            throw new InvalidProductDataException("El precio debe ser mayor que cero (I-1)");
        }
        if (amount.scale() > 2) {
            throw new InvalidProductDataException("El importe no admite más de 2 decimales: " + amount);
        }
        if (currency == null || !SUPPORTED_CURRENCIES.contains(currency)) {
            throw new InvalidProductDataException("Moneda no soportada: " + currency + " (fase 1: EUR)");
        }
    }

    public static Money of(BigDecimal amount, String currency) {
        return new Money(amount, currency);
    }
}
