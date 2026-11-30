package es.ugarrio.arqui.order.domain.payment;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;

/**
 * Asiento del registro auditable del pago. rawPayload solo en CALLBACK_RECEIVED:
 * el callback crudo del banco, tal cual llegó (jsonb en pay_payment_event).
 */
public record PaymentAuditEntry(PaymentAuditType type, String rawPayload, Instant occurredAt) {

    public PaymentAuditEntry {
        if (type == null || occurredAt == null) {
            throw new InvalidOrderDataException("Asiento de auditoría de pago incompleto");
        }
    }
}
