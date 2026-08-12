package es.ugarrio.arqui.order.domain.payment;

/** Tipos del registro auditable (pay_payment_event): con dinero, "¿qué pasó?" siempre tiene respuesta. */
public enum PaymentAuditType {
    CREATED,
    SUBMITTED,
    CALLBACK_RECEIVED,
    AUTHORIZED,
    REJECTED,
    ABANDONED,
    REFUND_REQUESTED,
    REFUNDED
}
