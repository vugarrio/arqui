package es.ugarrio.arqui.order.domain.payment;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;

/**
 * Máquina de estados del intento de pago (flujo 2c del análisis):
 *
 * <pre>
 * CREATED → SUBMITTED → AUTHORIZED → REFUNDED   (cancelación o callback tardío)
 *                     → REJECTED                (terminal; código definitivo/recuperable)
 *                     → ABANDONED → AUTHORIZED  (callback tardío → refund automático)
 * </pre>
 *
 * A-5: el banco mock autoriza y captura en un paso — AUTHORIZED = cobrado.
 */
public sealed interface PaymentIntentStatus {

    record Created() implements PaymentIntentStatus {
    }

    record Submitted(Instant submittedAt, String bankReference) implements PaymentIntentStatus {
        public Submitted {
            if (submittedAt == null) {
                throw new InvalidOrderDataException("El envío al banco exige fecha");
            }
            if (bankReference == null || bankReference.isBlank()) {
                throw new InvalidOrderDataException("El envío al banco exige referencia");
            }
        }
    }

    record Authorized(Instant authorizedAt) implements PaymentIntentStatus {
        public Authorized {
            if (authorizedAt == null) {
                throw new InvalidOrderDataException("La autorización exige fecha");
            }
        }
    }

    /** Terminal. recoverable decide si el pedido sigue PENDING_PAYMENT (reintento, UC-12). */
    record Rejected(Instant rejectedAt, String failureCode, boolean recoverable)
            implements PaymentIntentStatus {
        public Rejected {
            if (rejectedAt == null) {
                throw new InvalidOrderDataException("El rechazo exige fecha");
            }
            if (failureCode == null || failureCode.isBlank()) {
                throw new InvalidOrderDataException("El rechazo exige código de fallo (A-10)");
            }
        }
    }

    /** Ventana de pago vencida sin respuesta del banco (UC-08 paso 4). */
    record Abandoned(Instant abandonedAt) implements PaymentIntentStatus {
        public Abandoned {
            if (abandonedAt == null) {
                throw new InvalidOrderDataException("El abandono exige fecha");
            }
        }
    }

    /** Terminal. El cliente recuperó su dinero (I-13: el pedido nunca resucita). */
    record Refunded(Instant refundedAt) implements PaymentIntentStatus {
        public Refunded {
            if (refundedAt == null) {
                throw new InvalidOrderDataException("La devolución exige fecha");
            }
        }
    }

    default String label() {
        return switch (this) {
            case Created c -> "CREATED";
            case Submitted s -> "SUBMITTED";
            case Authorized a -> "AUTHORIZED";
            case Rejected r -> "REJECTED";
            case Abandoned a -> "ABANDONED";
            case Refunded r -> "REFUNDED";
        };
    }
}
