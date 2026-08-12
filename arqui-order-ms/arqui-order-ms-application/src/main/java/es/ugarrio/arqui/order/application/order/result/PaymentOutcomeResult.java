package es.ugarrio.arqui.order.application.order.result;

/** Respuesta del pedido al módulo payment a través de la frontera (I-18). */
public enum PaymentOutcomeResult {
    /** PENDING_PAYMENT → PAID (+ DELIVERED si 100 % digital); reserva confirmada; OrderPaid en outbox. */
    ORDER_PAID,
    /** Rechazo recuperable: el pedido sigue PENDING_PAYMENT y la reserva viva (UC-12). */
    ORDER_KEPT_PENDING,
    /** Rechazo definitivo: PENDING_PAYMENT → PAYMENT_FAILED; reserva liberada. */
    ORDER_PAYMENT_FAILED,
    /** El pedido ya no era cobrable (EXPIRED, carrera con el timer): payment debe devolver el dinero. */
    ORDER_NOT_CHARGEABLE
}
