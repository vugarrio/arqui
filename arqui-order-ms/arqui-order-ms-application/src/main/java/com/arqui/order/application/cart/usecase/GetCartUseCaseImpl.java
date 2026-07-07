package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.GetCartUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;

public class GetCartUseCaseImpl implements GetCartUseCase {

    private final CartRepository cartRepository;
    private final CartViewProjector projector;

    public GetCartUseCaseImpl(CartRepository cartRepository, CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.projector = projector;
    }

    @Override
    public CartView execute(String cartId) {
        var cart = cartRepository.findById(cartId).orElseGet(() -> Cart.empty(cartId));
        return projector.project(cart);
    }
}
