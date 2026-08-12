package es.ugarrio.arqui.order.domain.shared;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Importe con moneda explícita (I-4: EUR en fase 2, la moneda viaja siempre).
 * A diferencia del Money de product-ms (precio &gt; 0), aquí admite cero: una cuota
 * de IVA al 0 % es un importe legítimo. Donde el negocio exige positivo (precio de
 * línea, importe de cobro) lo impone quien lo usa con {@link #isPositive()}.
 */
public record Money(BigDecimal amount, String currency) {

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of("EUR");

    public Money {
        if (amount == null) {
            throw new InvalidOrderDataException("El importe es obligatorio");
        }
        if (amount.signum() < 0) {
            throw new InvalidOrderDataException("El importe no puede ser negativo: " + amount);
        }
        if (amount.scale() > 2) {
            throw new InvalidOrderDataException("El importe no admite más de 2 decimales: " + amount);
        }
        if (currency == null || !SUPPORTED_CURRENCIES.contains(currency)) {
            throw new InvalidOrderDataException("Moneda no soportada: " + currency + " (fase 2: EUR)");
        }
    }

    public static Money of(BigDecimal amount, String currency) {
        return new Money(amount, currency);
    }

    public static Money zero(String currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount), currency);
    }

    public Money multiply(int quantity) {
        return new Money(amount.multiply(BigDecimal.valueOf(quantity)), currency);
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    private void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new InvalidOrderDataException(
                    "Operación entre monedas distintas: " + currency + " y " + other.currency);
        }
    }
}
