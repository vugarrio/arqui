package es.ugarrio.arqui.order.domain.promotion;

import java.time.Instant;

/**
 * Estado del canje: PENDING → CONFIRMED (el pago llegó) xor RELEASED (el pedido murió
 * sin pagar). Espejo literal de ReservationState (I-22 = I-8 otra vez): todo canje
 * pendiente tiene exactamente un desenlace, no hay canjes eternos.
 */
public sealed interface RedemptionState {

    String label();

    record Pending() implements RedemptionState {
        @Override
        public String label() {
            return "PENDING";
        }
    }

    record Confirmed(Instant at) implements RedemptionState {
        @Override
        public String label() {
            return "CONFIRMED";
        }
    }

    record Released(Instant at) implements RedemptionState {
        @Override
        public String label() {
            return "RELEASED";
        }
    }
}
