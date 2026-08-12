package es.ugarrio.arqui.order.domain.exception;

/** Ya existe un cupón con ese código (UC-13; el unique de BD es la última defensa). → 409 */
public final class CouponCodeTakenException extends OrderException {

    public CouponCodeTakenException(String code) {
        super("Ya existe un cupón con el código " + code);
    }
}
