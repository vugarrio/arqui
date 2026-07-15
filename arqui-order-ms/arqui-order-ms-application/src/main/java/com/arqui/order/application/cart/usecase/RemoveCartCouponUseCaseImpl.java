package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.RemoveCartCouponUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** UC-17. Idempotente: quitar un cupón que no está anotado devuelve el carrito tal cual. */
public class RemoveCartCouponUseCaseImpl implements RemoveCartCouponUseCase {

    private static final Logger log = LoggerFactory.getLogger(RemoveCartCouponUseCaseImpl.class);

    private final CartRepository cartRepository;
    private final CartViewProjector projector;

    public RemoveCartCouponUseCaseImpl(CartRepository cartRepository, CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.projector = projector;
    }

    @Override
    public CartView execute(String cartId) {
        var cart = cartRepository.findById(cartId).orElseGet(() -> Cart.empty(cartId));
        if (cart.couponCode() != null) {
            cart.removeCoupon();
            cartRepository.save(cart);
        }

        var view = projector.project(cart);
        log.debug("[RemoveCartCoupon] Cupón eliminado del carrito {}", cartId);
        return view;
    }
}
