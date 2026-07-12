package com.arqui.order.application.port.in.cart;

import com.arqui.order.application.cart.result.CartView;

/** UC-17: quita la anotación del cupón. Idempotente — sin cupón anotado también responde el carrito. */
public interface RemoveCartCouponUseCase {

    CartView execute(String cartId);
}
