package es.ugarrio.arqui.order.domain.exception;

/** Transición fuera del ciclo de vida del pedido (I-5: máquina de estados cerrada). → 409 */
public final class InvalidOrderStateException extends OrderException {

    public InvalidOrderStateException(String targetState, String currentState) {
        super("Transición inválida a " + targetState + " desde " + currentState + " (I-5)");
    }
}
