package es.ugarrio.arqui.order.domain.exception;

/** Ya hay un PaymentIntent EN CURSO para el pedido (I-12: máximo uno). → 409 */
public final class PaymentAlreadyInFlightException extends OrderException {

    public PaymentAlreadyInFlightException(String orderId) {
        super("Ya existe un intento de pago en curso para el pedido " + orderId + " (I-12)");
    }
}
