package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.command.AddItemToCartCommand;
import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.AddItemToCartUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import com.arqui.order.domain.cart.Cart;
import com.arqui.order.domain.exception.ProductNotPurchasableException;
import com.arqui.order.domain.replica.ProductReplica;

import java.time.Clock;
import java.util.List;

// Sin @Service/@Transactional: bean y frontera (no hay tx SQL; Redis) en boot (patrón user-ms).
public class AddItemToCartUseCaseImpl implements AddItemToCartUseCase {

    private final CartRepository cartRepository;
    private final ProductReplicaRepository productReplicaRepository;
    private final CartViewProjector projector;
    private final Clock clock;

    public AddItemToCartUseCaseImpl(CartRepository cartRepository,
                                    ProductReplicaRepository productReplicaRepository,
                                    CartViewProjector projector,
                                    Clock clock) {
        this.cartRepository = cartRepository;
        this.productReplicaRepository = productReplicaRepository;
        this.projector = projector;
        this.clock = clock;
    }

    @Override
    public CartView execute(AddItemToCartCommand command) {
        // I-15: solo productos existentes y comprables en la réplica.
        var replica = productReplicaRepository.findById(command.productId())
                .filter(ProductReplica::purchasable)
                .orElseThrow(() -> new ProductNotPurchasableException(List.of(command.productId())));

        var cart = cartRepository.findById(command.cartId())
                .orElseGet(() -> Cart.empty(command.cartId()));
        cart.addLine(replica.productId(), command.quantity(), clock.instant());
        cartRepository.save(cart); // el adapter renueva el TTL deslizante

        return projector.project(cart);
    }
}
