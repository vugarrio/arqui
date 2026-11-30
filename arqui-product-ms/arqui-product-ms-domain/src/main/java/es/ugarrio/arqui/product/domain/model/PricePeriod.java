package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

import java.time.Instant;

/**
 * Vigencia de precio dentro del historial del agregado (I-7): quién, cuándo y por qué.
 * validTo == null significa "vigente ahora". La ausencia de huecos/solapes NO se valida
 * aquí: la garantiza {@link Product#changePrice} por construcción (cierra y abre en el
 * mismo instante).
 */
public record PricePeriod(Money price, Instant validFrom, Instant validTo, String reason, String changedBy) {

    public PricePeriod {
        if (price == null) {
            throw new InvalidProductDataException("La vigencia de precio requiere un precio");
        }
        if (validFrom == null) {
            throw new InvalidProductDataException("La vigencia de precio requiere fecha de inicio");
        }
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new InvalidProductDataException("La vigencia no puede cerrarse antes de abrirse (I-7)");
        }
        if (reason == null || reason.isBlank()) {
            throw new InvalidProductDataException("El cambio de precio requiere un motivo (UC-04)");
        }
        if (changedBy == null || changedBy.isBlank()) {
            throw new InvalidProductDataException("El cambio de precio requiere el autor");
        }
    }

    public boolean isCurrent() {
        return validTo == null;
    }

    PricePeriod closedAt(Instant instant) {
        return new PricePeriod(price, validFrom, instant, reason, changedBy);
    }
}
