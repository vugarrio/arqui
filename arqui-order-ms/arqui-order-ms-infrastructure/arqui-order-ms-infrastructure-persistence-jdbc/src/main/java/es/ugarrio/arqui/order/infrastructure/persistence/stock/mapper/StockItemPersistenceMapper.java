package es.ugarrio.arqui.order.infrastructure.persistence.stock.mapper;

import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.stock.ReservationState;
import es.ugarrio.arqui.order.domain.stock.StockItem;
import es.ugarrio.arqui.order.domain.stock.StockReservation;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.stock.entity.StockReservationEntity;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Mapper explícito entity ↔ domain del agregado StockItem. Reconstitución con
 * {@link StockItem#reconstitute} / {@link StockReservation#reconstitute}: no re-valida.
 * El estado sealed de la reserva se serializa a token + expires_at/resolved_at.
 *
 * Raíz y reservas se mapean por separado (D-5): la raíz no lleva ya la colección anidada,
 * el adapter combina {@code StockItemEntity} + {@code List<StockReservationEntity>} leídos
 * por SQL directo.
 */
public final class StockItemPersistenceMapper {

    private StockItemPersistenceMapper() {
    }

    public static StockItemEntity toEntity(StockItem item, Instant updatedAt) {
        return new StockItemEntity(item.productId(), item.onHand(), item.version(), updatedAt);
    }

    public static StockItem toDomain(StockItemEntity entity, List<StockReservationEntity> reservationEntities) {
        List<StockReservation> reservations = reservationEntities.stream()
                .map(StockItemPersistenceMapper::toDomain)
                .toList();
        return StockItem.reconstitute(entity.productId(), entity.onHand(), reservations, entity.version());
    }

    // ------------------------------------------------------------------ reservas

    public static StockReservationEntity toEntity(StockReservation r, UUID productId) {
        var state = r.state();
        return new StockReservationEntity(
                r.id(),
                productId,
                r.orderId().value(),
                r.quantity(),
                state.label(),
                state instanceof ReservationState.Active a ? a.expiresAt() : null,
                resolvedAt(state));
    }

    private static StockReservation toDomain(StockReservationEntity e) {
        ReservationState state = switch (e.status()) {
            case "ACTIVE" -> new ReservationState.Active(e.expiresAt());
            case "CONFIRMED" -> new ReservationState.Confirmed(e.resolvedAt());
            case "RELEASED" -> new ReservationState.Released(e.resolvedAt());
            default -> throw new IllegalStateException("Estado de reserva desconocido en BD: " + e.status());
        };
        return StockReservation.reconstitute(e.id(), OrderId.of(e.orderId()), e.quantity(), state);
    }

    private static Instant resolvedAt(ReservationState state) {
        return switch (state) {
            case ReservationState.Active a -> null;
            case ReservationState.Confirmed c -> c.confirmedAt();
            case ReservationState.Released r -> r.releasedAt();
        };
    }
}
