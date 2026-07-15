package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.command.RemoveCartLineCommand;
import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.RemoveCartLineUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RemoveCartLineUseCaseImpl implements RemoveCartLineUseCase {

    private static final Logger log = LoggerFactory.getLogger(RemoveCartLineUseCaseImpl.class);

    private final CartRepository cartRepository;
    private final CartViewProjector projector;

    public RemoveCartLineUseCaseImpl(CartRepository cartRepository, CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.projector = projector;
    }

    @Override
    public CartView execute(RemoveCartLineCommand command) {
        var cart = cartRepository.findById(command.cartId()).orElseGet(() -> Cart.empty(command.cartId()));
        cart.removeLine(command.productId());
        // Quitar la última línea deja carrito vacío (estado válido): se guarda igualmente.
        cartRepository.save(cart);

        var view = projector.project(cart);
        log.debug("[RemoveCartLine] Línea {} eliminada del carrito {}", command.productId(), command.cartId());
        return view;
    }
}
