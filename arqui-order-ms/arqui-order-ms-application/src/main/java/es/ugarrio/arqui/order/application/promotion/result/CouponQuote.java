package es.ugarrio.arqui.order.application.promotion.result;

import es.ugarrio.arqui.order.domain.shared.Money;

/**
 * Resultado PLANO de la consulta sin efectos (UC-16 y proyección del carrito). Tipos
 * planos a propósito: los controllers viven fuera de la frontera del módulo promotion
 * (I-25) y no pueden depender de su modelo (QuoteResult/CouponRejection).
 * reasonCode: NOT_FOUND | INACTIVE | NOT_YET_VALID | EXPIRED | EXHAUSTED | ALREADY_USED
 * | MINIMUM_NOT_REACHED — null cuando applicable. message: texto de negocio del rechazo
 * (null cuando applicable), listo para mostrar o para CouponRejectedException.
 */
public record CouponQuote(String code, boolean applicable, String reasonCode, String message,
                          Money minimumRequired, Money discountAmount) {

    public static CouponQuote granted(String code, Money discountAmount) {
        return new CouponQuote(code, true, null, null, null, discountAmount);
    }

    public static CouponQuote denied(String code, String reasonCode, String message,
                                     Money minimumRequired) {
        return new CouponQuote(code, false, reasonCode, message, minimumRequired, null);
    }
}
