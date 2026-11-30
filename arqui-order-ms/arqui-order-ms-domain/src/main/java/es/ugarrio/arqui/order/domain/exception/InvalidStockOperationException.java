package es.ugarrio.arqui.order.domain.exception;

/** Operación de stock que rompe I-7/I-8/I-11 (cantidad inválida, reserva inexistente…). → 409 */
public final class InvalidStockOperationException extends OrderException {

    public InvalidStockOperationException(String message) {
        super(message);
    }
}
