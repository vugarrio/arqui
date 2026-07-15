package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.port.in.cart.ClearCartUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClearCartUseCaseImpl implements ClearCartUseCase {

    private static final Logger log = LoggerFactory.getLogger(ClearCartUseCaseImpl.class);

    private final CartRepository cartRepository;

    public ClearCartUseCaseImpl(CartRepository cartRepository) {
        this.cartRepository = cartRepository;
    }

    @Override
    public void execute(String cartId) {
        cartRepository.delete(cartId);
        log.debug("[ClearCart] Carrito {} vaciado", cartId);
    }
}
