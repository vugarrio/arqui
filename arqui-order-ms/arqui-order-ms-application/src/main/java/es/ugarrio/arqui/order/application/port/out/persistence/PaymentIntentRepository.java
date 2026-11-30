package es.ugarrio.arqui.order.application.port.out.persistence;

import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentId;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.util.Optional;

/**
 * SOLO lo usa el módulo payment (I-18, vigilado por ArchUnit). El adapter persiste
 * pay_payment_intent y, con cada save, los asientos de pullAuditEntries() en
 * pay_payment_event.
 */
public interface PaymentIntentRepository {

    PaymentIntent save(PaymentIntent intent);

    Optional<PaymentIntent> findById(PaymentIntentId id);

    /** El callback llega con nuestra clave de idempotencia como referencia de cobro. */
    Optional<PaymentIntent> findByIdempotencyKey(String idempotencyKey);

    /** I-12: como mucho hay uno (constraint parcial en BD lo respalda). */
    Optional<PaymentIntent> findInFlightByOrderId(OrderId orderId);

    /** attemptNo del siguiente intento. */
    int countByOrderId(OrderId orderId);
}
