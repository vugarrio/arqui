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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Sin @Service/@Transactional: bean y frontera (no hay tx SQL; Redis) en bootstrap (patrón user-ms).
public class AddItemToCartUseCaseImpl implements AddItemToCartUseCase {

    private static final Logger log = LoggerFactory.getLogger(AddItemToCartUseCaseImpl.class);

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

        var view = projector.project(cart);
        log.debug("[AddItemToCart] Item {} (x{}) añadido al carrito {}", replica.productId(), command.quantity(), command.cartId());
        return view;
    }
}
