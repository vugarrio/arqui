package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;

/**
 * Estado de una reserva (I-8): toda reserva ACTIVA acaba en exactamente un desenlace —
 * CONFIRMED (el pago llegó, on_hand baja) xor RELEASED (expiración o fallo definitivo).
 * No hay reservas eternas: Active lleva su vencimiento.
 */
public sealed interface ReservationState {

    record Active(Instant expiresAt) implements ReservationState {
        public Active {
            if (expiresAt == null) {
                throw new InvalidOrderDataException("Una reserva activa exige vencimiento (I-8)");
            }
        }
    }

    record Confirmed(Instant confirmedAt) implements ReservationState {
        public Confirmed {
            if (confirmedAt == null) {
                throw new InvalidOrderDataException("La confirmación exige fecha");
            }
        }
    }

    record Released(Instant releasedAt) implements ReservationState {
        public Released {
            if (releasedAt == null) {
                throw new InvalidOrderDataException("La liberación exige fecha");
            }
        }
    }

    default String label() {
        return switch (this) {
            case Active a -> "ACTIVE";
            case Confirmed c -> "CONFIRMED";
            case Released r -> "RELEASED";
        };
    }
}
