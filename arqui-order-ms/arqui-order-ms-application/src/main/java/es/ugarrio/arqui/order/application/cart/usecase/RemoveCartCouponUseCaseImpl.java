package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;

import lombok.extern.slf4j.Slf4j;

/** UC-17. Idempotente: quitar un cupón que no está anotado devuelve el carrito tal cual. */
@Slf4j
public class RemoveCartCouponUseCaseImpl implements RemoveCartCouponUseCase {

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
