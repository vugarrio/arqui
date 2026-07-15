package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.command.ChangeCartLineQuantityCommand;
import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.ChangeCartLineQuantityUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ChangeCartLineQuantityUseCaseImpl implements ChangeCartLineQuantityUseCase {

    private static final Logger log = LoggerFactory.getLogger(ChangeCartLineQuantityUseCaseImpl.class);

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

        var view = projector.project(cart);
        log.debug("[ChangeCartLineQuantity] Línea {} del carrito {} a cantidad {}",
                command.productId(), command.cartId(), command.quantity());
        return view;
    }
}
