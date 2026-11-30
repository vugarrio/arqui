package es.ugarrio.arqui.order.infrastructure.persistence.payment.mapper;

import es.ugarrio.arqui.order.infrastructure.persistence.payment.entity.PaymentIntentEntity;

import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentId;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;

/**
 * Mapper explícito entity ↔ domain del agregado PaymentIntent (módulo payment, I-18).
 * El estado sealed se desnormaliza a token + bank_reference, failure_code/recoverable,
 * submitted_at y resolved_at, y se reconstruye con un switch exhaustivo. Los asientos NO
 * están aquí: los inserta el adapter aparte con cada save.
 */
public final class PaymentIntentPersistenceMapper {

    private PaymentIntentPersistenceMapper() {
    }

    public static PaymentIntentEntity toEntity(PaymentIntent intent) {
        var status = intent.status();
        return new PaymentIntentEntity(
                intent.id().value(),
                intent.version(),
                intent.orderId().value(),
                intent.attemptNo(),
                intent.amount().amount(),
                intent.amount().currency(),
                status.label(),
                intent.idempotencyKey(),
                bankReference(status),
                failureCode(status),
                failureRecoverable(status),
                intent.createdAt(),
                submittedAt(status),
                resolvedAt(status));
    }

    public static PaymentIntent toDomain(PaymentIntentEntity e) {
        var status = toStatus(e);
        return PaymentIntent.reconstitute(
                PaymentIntentId.of(e.id()),
                OrderId.of(e.orderId()),
                e.attemptNo(),
                Money.of(e.amount(), e.currency()),
                e.idempotencyKey(),
                e.createdAt(),
                status,
                e.version());
    }

    // ------------------------------------------------------------------ estado

    private static PaymentIntentStatus toStatus(PaymentIntentEntity e) {
        return switch (e.status()) {
            case "CREATED" -> new PaymentIntentStatus.Created();
            case "SUBMITTED" -> new PaymentIntentStatus.Submitted(e.submittedAt(), e.bankReference());
            case "AUTHORIZED" -> new PaymentIntentStatus.Authorized(e.resolvedAt());
            case "REJECTED" -> new PaymentIntentStatus.Rejected(e.resolvedAt(), e.failureCode(),
                    Boolean.TRUE.equals(e.failureRecoverable()));
            case "ABANDONED" -> new PaymentIntentStatus.Abandoned(e.resolvedAt());
            case "REFUNDED" -> new PaymentIntentStatus.Refunded(e.resolvedAt());
            default -> throw new IllegalStateException("Estado de pago desconocido en BD: " + e.status());
        };
    }

    private static String bankReference(PaymentIntentStatus s) {
        return s instanceof PaymentIntentStatus.Submitted sub ? sub.bankReference() : null;
    }

    private static String failureCode(PaymentIntentStatus s) {
        return s instanceof PaymentIntentStatus.Rejected r ? r.failureCode() : null;
    }

    private static Boolean failureRecoverable(PaymentIntentStatus s) {
        return s instanceof PaymentIntentStatus.Rejected r ? r.recoverable() : null;
    }

    private static Instant submittedAt(PaymentIntentStatus s) {
        return s instanceof PaymentIntentStatus.Submitted sub ? sub.submittedAt() : null;
    }

    /** Instante de resolución (para AUTHORIZED/REJECTED/ABANDONED/REFUNDED). */
    private static Instant resolvedAt(PaymentIntentStatus s) {
        return switch (s) {
            case PaymentIntentStatus.Created c -> null;
            case PaymentIntentStatus.Submitted sub -> null;
            case PaymentIntentStatus.Authorized a -> a.authorizedAt();
            case PaymentIntentStatus.Rejected r -> r.rejectedAt();
            case PaymentIntentStatus.Abandoned a -> a.abandonedAt();
            case PaymentIntentStatus.Refunded r -> r.refundedAt();
        };
    }
}
