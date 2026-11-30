package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;
import java.util.UUID;

/**
 * Asiento del libro de movimientos (I-11): todo cambio de on_hand deja rastro.
 * onHandAfter cuenta la historia completa hasta ese punto — auditar sin reconstruir.
 *
 * La identidad la genera el DOMINIO ({@link StockMovementId#newId()}, UUIDv7), no el adapter
 * (cierra D-10): un movimiento ya es referenciable desde el momento en que el agregado lo
 * produce, sin esperar a que se persista.
 */
public record StockMovement(StockMovementId id, UUID productId, StockMovementType type,
                            int quantityDelta, int onHandAfter, String reference, String actor,
                            Instant occurredAt) {

    public StockMovement {
        if (id == null) {
            throw new InvalidOrderDataException("Todo movimiento exige identidad (D-10)");
        }
        if (productId == null || type == null || occurredAt == null) {
            throw new InvalidOrderDataException("Movimiento de stock incompleto");
        }
        if (quantityDelta == 0) {
            throw new InvalidOrderDataException("Un movimiento de stock no puede ser de 0 unidades");
        }
        if (reference == null || reference.isBlank()) {
            throw new InvalidOrderDataException("Todo movimiento exige referencia o motivo (I-11)");
        }
        if (actor == null || actor.isBlank()) {
            throw new InvalidOrderDataException("Todo movimiento exige actor (I-11)");
        }
        if (onHandAfter < 0) {
            throw new InvalidOrderDataException("on_hand no puede quedar negativo (I-7)");
        }
    }
}
