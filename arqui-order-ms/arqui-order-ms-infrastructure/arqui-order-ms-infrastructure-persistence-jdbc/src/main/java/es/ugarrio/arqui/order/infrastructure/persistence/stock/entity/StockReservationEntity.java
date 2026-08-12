package es.ugarrio.arqui.order.infrastructure.persistence.stock.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * Reserva de stock (D-5): ya NO es {@code @MappedCollection} de StockItemEntity — el adapter
 * la lee/escribe con SQL directo sobre stock_reservation (INSERT ... ON CONFLICT DO UPDATE
 * para la escritura, SELECT ... WHERE product_id IN (:ids) para la lectura), fila a fila en
 * vez de reescribir todo el agregado. status = ACTIVE|CONFIRMED|RELEASED; expires_at solo
 * relevante en ACTIVE.
 */
public record StockReservationEntity(
        UUID id,
        UUID productId,
        UUID orderId,
        int quantity,
        String status,
        Instant expiresAt,
        Instant resolvedAt) {
}
