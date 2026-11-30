package es.ugarrio.arqui.order.domain.exception;

/** El cupón no existe (operaciones de administración; el canje usa CouponRejection.NotFound). → 404 */
public final class CouponNotFoundException extends OrderException {

    public CouponNotFoundException(String code) {
        super("Cupón no encontrado: " + code);
    }
}
