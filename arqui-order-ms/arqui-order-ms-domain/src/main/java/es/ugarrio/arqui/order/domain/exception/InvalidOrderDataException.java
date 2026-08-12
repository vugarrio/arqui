package es.ugarrio.arqui.order.domain.exception;

/** Datos inválidos en el modelo de pedidos/carrito (invariantes estructurales). → 400 */
public final class InvalidOrderDataException extends OrderException {

    public InvalidOrderDataException(String message) {
        super(message);
    }
}
