package es.ugarrio.arqui.order.domain.exception;

/** Datos de cupón inválidos al crear o reconstituir (I-21). → 400 */
public final class InvalidCouponDataException extends OrderException {

    public InvalidCouponDataException(String message) {
        super(message);
    }
}
