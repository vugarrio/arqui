package es.ugarrio.arqui.order.application.promotion.result;

import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;

/**
 * Resultado PLANO del canje (UC-18): lo que el checkout necesita para construir el
 * snapshot AppliedDiscount del pedido — sin exponer el modelo de promotion (I-25).
 * type: PERCENT | FIXED_AMOUNT.
 */
public record RedeemedCoupon(String code, String type, BigDecimal value, Money amount) {
}
