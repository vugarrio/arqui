package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.port.in.cart.ClearCartUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;

public class ClearCartUseCaseImpl implements ClearCartUseCase {

    private final CartRepository cartRepository;

    public ClearCartUseCaseImpl(CartRepository cartRepository) {
        this.cartRepository = cartRepository;
    }

    @Override
    public void execute(String cartId) {
        cartRepository.delete(cartId);
    }
}
