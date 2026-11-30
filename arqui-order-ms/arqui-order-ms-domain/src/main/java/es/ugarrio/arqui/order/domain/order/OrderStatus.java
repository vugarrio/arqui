package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;

/**
 * Ciclo de vida del pedido (I-5, diagrama de architecture.md):
 *
 * <pre>
 * PENDING_PAYMENT → PAID → SHIPPED → DELIVERED
 *       │      │            (100 % digital: PAID → DELIVERED directo, A-7)
 *       ▼      ▼
 *   EXPIRED  PAYMENT_FAILED          PAID → CANCELLED (con refund, aplazado a fase 3)
 * </pre>
 *
 * CREATED es un paso efímero DENTRO de la transacción de checkout: la factoría
 * {@link Order#checkout} entrega el agregado ya en PENDING_PAYMENT — un pedido persistido
 * en CREATED sería una promesa sin reserva, que I-6 prohíbe.
 *
 * Sealed porque los estados llevan datos distintos (expiresAt, paidAt…) y las transiciones
 * se resuelven con switch exhaustivo: añadir un estado en fase 3-4 rompe la compilación de
 * cada transición — el aviso que queremos.
 */
public sealed interface OrderStatus {

    record PendingPayment(Instant expiresAt) implements OrderStatus {
        public PendingPayment {
            if (expiresAt == null) {
                throw new InvalidOrderDataException("La ventana de pago (expiresAt) es obligatoria");
            }
        }
    }

    record Paid(Instant paidAt) implements OrderStatus {
        public Paid {
            if (paidAt == null) {
                throw new InvalidOrderDataException("La fecha de pago es obligatoria");
            }
        }
    }

    record Shipped(Instant shippedAt) implements OrderStatus {
        public Shipped {
            if (shippedAt == null) {
                throw new InvalidOrderDataException("La fecha de envío es obligatoria");
            }
        }
    }

    /** Terminal. */
    record Delivered(Instant deliveredAt) implements OrderStatus {
        public Delivered {
            if (deliveredAt == null) {
                throw new InvalidOrderDataException("La fecha de entrega es obligatoria");
            }
        }
    }

    /** Terminal (I-5). El pedido nunca resucita (I-13). */
    record Expired(Instant expiredAt) implements OrderStatus {
        public Expired {
            if (expiredAt == null) {
                throw new InvalidOrderDataException("La fecha de expiración es obligatoria");
            }
        }
    }

    /** Terminal (I-5): rechazo definitivo del banco. */
    record PaymentFailed(Instant failedAt) implements OrderStatus {
        public PaymentFailed {
            if (failedAt == null) {
                throw new InvalidOrderDataException("La fecha del fallo de pago es obligatoria");
            }
        }
    }

    /** Terminal. La transición PAID → CANCELLED (con refund) se implementa en fase 3. */
    record Cancelled(Instant cancelledAt, String reason) implements OrderStatus {
        public Cancelled {
            if (cancelledAt == null) {
                throw new InvalidOrderDataException("La fecha de cancelación es obligatoria");
            }
        }
    }

    default String label() {
        return switch (this) {
            case PendingPayment p -> "PENDING_PAYMENT";
            case Paid p -> "PAID";
            case Shipped s -> "SHIPPED";
            case Delivered d -> "DELIVERED";
            case Expired e -> "EXPIRED";
            case PaymentFailed f -> "PAYMENT_FAILED";
            case Cancelled c -> "CANCELLED";
        };
    }
}
