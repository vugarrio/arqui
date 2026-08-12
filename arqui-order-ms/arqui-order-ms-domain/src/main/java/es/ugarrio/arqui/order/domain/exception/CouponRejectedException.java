package es.ugarrio.arqui.order.domain.exception;

/**
 * El cupón anotado no puede canjearse: el checkout entero aborta (I-19, UC-18 flujo 2a).
 * Lleva el código de motivo PLANO (NOT_FOUND | INACTIVE | NOT_YET_VALID | EXPIRED |
 * EXHAUSTED | ALREADY_USED | MINIMUM_NOT_REACHED) en vez del sealed CouponRejection:
 * el RestExceptionHandler vive fuera de la frontera del módulo promotion (I-25) y no
 * puede depender de su modelo — mismo criterio que AppliedDiscount con tipos planos.
 */
public final class CouponRejectedException extends OrderException {

    private final String reasonCode;

    public CouponRejectedException(String reasonCode, String message) {
        super(message);
        this.reasonCode = reasonCode;
    }

    public String reasonCode() {
        return reasonCode;
    }
}
