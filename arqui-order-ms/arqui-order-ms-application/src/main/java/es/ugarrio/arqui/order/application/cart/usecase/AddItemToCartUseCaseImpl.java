package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.cart.command.AddItemToCartCommand;
import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.port.in.cart.AddItemToCartUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;
import es.ugarrio.arqui.order.domain.exception.ProductNotPurchasableException;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;

import java.time.Clock;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

// Sin @Service ni @Transactional: el bean se declara en bootstrap sin proxy transaccional,
// el carrito vive en Redis y no hay tx SQL que abrir.
@Slf4j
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

        var view = projector.project(cart);
        log.debug("[AddItemToCart] Item {} (x{}) añadido al carrito {}", replica.productId(), command.quantity(), command.cartId());
        return view;
    }
}
