package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.port.in.cart.ClearCartUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ClearCartUseCaseImpl implements ClearCartUseCase {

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
