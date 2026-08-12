package es.ugarrio.arqui.order.application.port.in.cart;

import es.ugarrio.arqui.order.application.cart.result.CartView;

/**
 * UC-16: valida el cupón HOY (consulta sin efectos de promotion) y lo ANOTA en el carrito.
 * No consume uso ni congela descuento — el canje real es del checkout (I-19).
 * Cupón no válido → CouponRejectedException con el motivo (el carrito no se toca).
 */
public interface ApplyCartCouponUseCase {

    CartView execute(String cartId, String code);
}
