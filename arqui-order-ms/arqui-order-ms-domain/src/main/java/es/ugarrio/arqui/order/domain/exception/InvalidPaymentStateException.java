package es.ugarrio.arqui.order.domain.exception;

/** Transición fuera de la máquina de estados del PaymentIntent (flujo 2c). → 409 */
public final class InvalidPaymentStateException extends OrderException {

    public InvalidPaymentStateException(String targetState, String currentState) {
        super("Transición de pago inválida a " + targetState + " desde " + currentState);
    }
}
