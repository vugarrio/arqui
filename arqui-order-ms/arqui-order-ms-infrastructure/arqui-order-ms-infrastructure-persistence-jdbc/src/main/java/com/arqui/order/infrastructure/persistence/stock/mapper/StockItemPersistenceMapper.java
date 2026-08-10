package com.arqui.order.infrastructure.persistence.stock.mapper;

import com.arqui.order.domain.shared.OrderId;
import com.arqui.order.domain.stock.ReservationState;
import com.arqui.order.domain.stock.StockItem;
import com.arqui.order.domain.stock.StockReservation;
import com.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import com.arqui.order.infrastructure.persistence.stock.entity.StockReservationEntity;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Mapper explícito entity ↔ domain del agregado StockItem. Reconstitución con
 * {@link StockItem#reconstitute} / {@link StockReservation#reconstitute}: no re-valida.
 * El estado sealed de la reserva se serializa a token + expires_at/resolved_at.
 */
public final class StockItemPersistenceMapper {

    private StockItemPersistenceMapper() {
    }

    public static StockItemEntity toEntity(StockItem item, Instant updatedAt) {
        var reservations = item.reservations().stream()
                .map(StockItemPersistenceMapper::toEntity)
                .collect(Collectors.toSet());
        return new StockItemEntity(item.productId(), item.onHand(), item.version(), updatedAt, reservations);
    }

    public static StockItem toDomain(StockItemEntity entity) {
        List<StockReservation> reservations = entity.reservations().stream()
                .map(StockItemPersistenceMapper::toDomain)
                .toList();
        return StockItem.reconstitute(entity.productId(), entity.onHand(), reservations, entity.version());
    }

    // ------------------------------------------------------------------ reservas

    private static StockReservationEntity toEntity(StockReservation r) {
        var state = r.state();
        return new StockReservationEntity(
                r.id(),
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
