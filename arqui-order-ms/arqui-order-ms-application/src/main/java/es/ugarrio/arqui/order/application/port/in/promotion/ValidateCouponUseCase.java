package es.ugarrio.arqui.order.application.port.in.promotion;

import es.ugarrio.arqui.order.application.promotion.result.CouponQuote;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.util.UUID;

/**
 * D-F4-3: la consulta SIN efectos y SIN lock — la usan aplicar cupón al carrito (UC-16)
 * y la proyección de ver carrito (validación perezosa). Una foto informativa puede quedar
 * obsoleta un segundo después: da igual, el canje del checkout (UC-18) revalida bajo lock
 * con LA MISMA regla de dominio (Coupon.quote).
 */
public interface ValidateCouponUseCase {

    CouponQuote execute(String code, UUID userId, Money grossTotal);
}
