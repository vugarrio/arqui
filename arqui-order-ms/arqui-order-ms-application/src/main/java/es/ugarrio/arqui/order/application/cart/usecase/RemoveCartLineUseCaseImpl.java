package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.cart.command.RemoveCartLineCommand;
import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartLineUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class RemoveCartLineUseCaseImpl implements RemoveCartLineUseCase {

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
