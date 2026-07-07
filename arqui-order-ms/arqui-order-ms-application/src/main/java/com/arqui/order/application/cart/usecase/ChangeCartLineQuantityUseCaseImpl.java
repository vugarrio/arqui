package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.command.ChangeCartLineQuantityCommand;
import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.ChangeCartLineQuantityUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;

public class ChangeCartLineQuantityUseCaseImpl implements ChangeCartLineQuantityUseCase {

    private final CartRepository cartRepository;
    private final CartViewProjector projector;

    public ChangeCartLineQuantityUseCaseImpl(CartRepository cartRepository, CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.projector = projector;
    }

    @Override
    public CartView execute(ChangeCartLineQuantityCommand command) {
        var cart = cartRepository.findById(command.cartId()).orElseGet(() -> Cart.empty(command.cartId()));
        cart.changeQuantity(command.productId(), command.quantity());
        cartRepository.save(cart);
        return projector.project(cart);
    }
}
