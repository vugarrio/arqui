package es.ugarrio.arqui.order.domain.cart;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;
import java.util.UUID;

/**
 * Línea de carrito: SOLO productId + cantidad (decisión de análisis 2a). Ni precio ni
 * nombre — eso se proyecta desde la réplica en cada lectura: el carrito no fija precio,
 * solo el checkout tiene valor contractual (I-15).
 */
public record CartLine(UUID productId, int quantity, Instant addedAt) {

    public CartLine {
        if (productId == null) {
            throw new InvalidOrderDataException("La línea de carrito requiere productId");
        }
        if (quantity < 1) {
            throw new InvalidOrderDataException("La cantidad del carrito debe ser >= 1 (I-15): " + quantity);
        }
        if (addedAt == null) {
            throw new InvalidOrderDataException("La línea de carrito requiere fecha de alta");
        }
    }
}
