package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.cart.command.ChangeCartLineQuantityCommand;
import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.port.in.cart.ChangeCartLineQuantityUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;

import lombok.extern.slf4j.Slf4j;

@Slf4j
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

        var view = projector.project(cart);
        log.debug("[ChangeCartLineQuantity] Línea {} del carrito {} a cantidad {}",
                command.productId(), command.cartId(), command.quantity());
        return view;
    }
}
