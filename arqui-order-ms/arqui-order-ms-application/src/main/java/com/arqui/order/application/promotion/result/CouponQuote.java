package com.arqui.order.application.promotion.result;

import com.arqui.order.domain.shared.Money;

/**
 * Resultado PLANO de la consulta sin efectos (UC-16 y proyección del carrito). Tipos
 * planos a propósito: los controllers viven fuera de la frontera del módulo promotion
 * (I-25) y no pueden depender de su modelo (QuoteResult/CouponRejection).
 * reasonCode: NOT_FOUND | INACTIVE | NOT_YET_VALID | EXPIRED | EXHAUSTED | ALREADY_USED
 * | MINIMUM_NOT_REACHED — null cuando applicable.
 */
public record CouponQuote(String code, boolean applicable, String reasonCode,
                          Money minimumRequired, Money discountAmount) {

    public static CouponQuote granted(String code, Money discountAmount) {
        return new CouponQuote(code, true, null, null, discountAmount);
    }

    public static CouponQuote denied(String code, String reasonCode, Money minimumRequired) {
        return new CouponQuote(code, false, reasonCode, minimumRequired, null);
    }
}
