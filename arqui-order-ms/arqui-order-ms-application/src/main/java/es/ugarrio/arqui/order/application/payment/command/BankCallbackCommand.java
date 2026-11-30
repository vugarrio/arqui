package es.ugarrio.arqui.order.application.payment.command;

/**
 * Callback del banco YA traducido por el ACL (el vocabulario del banco muere en el
 * adapter): paymentReference = nuestra clave de idempotencia del intento;
 * recoverable viene del mapeo de códigos del mock (A-10); rawPayload = el callback
 * crudo tal cual llegó, para el registro auditable (pay_payment_event).
 */
public record BankCallbackCommand(String paymentReference, Outcome outcome,
                                  String failureCode, boolean recoverable, String rawPayload) {

    public enum Outcome {
        AUTHORIZED,
        REJECTED
    }
}
