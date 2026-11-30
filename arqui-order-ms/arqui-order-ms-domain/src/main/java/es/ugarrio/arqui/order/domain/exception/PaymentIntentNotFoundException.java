package es.ugarrio.arqui.order.domain.exception;

/** Callback del banco con referencia desconocida — se registra y se rechaza. → 404 */
public final class PaymentIntentNotFoundException extends OrderException {

    public PaymentIntentNotFoundException(String reference) {
        super("No existe intento de pago con referencia: " + reference);
    }
}
