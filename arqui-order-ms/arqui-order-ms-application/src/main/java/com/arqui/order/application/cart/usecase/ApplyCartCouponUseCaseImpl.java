package com.arqui.order.application.cart.usecase;

import com.arqui.order.application.cart.result.CartView;
import com.arqui.order.application.cart.usecase.support.CartViewProjector;
import com.arqui.order.application.port.in.cart.ApplyCartCouponUseCase;
import com.arqui.order.application.port.in.promotion.ValidateCouponUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import com.arqui.order.domain.cart.Cart;
import com.arqui.order.domain.cart.CartLine;
import com.arqui.order.domain.exception.CouponRejectedException;
import com.arqui.order.domain.replica.ProductReplica;
import com.arqui.order.domain.shared.Money;

import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * UC-16. La validación usa el total bruto de las líneas COMPRABLES (el mismo que proyecta
 * el carrito): anotar un cupón que hoy no vale sería sembrar un checkout roto. Si el cupón
 * deja de valer DESPUÉS de anotarlo, la proyección lo señaliza (validación perezosa) —
 * esta comprobación es cortesía de UX, el contrato lo da el canje del checkout.
 */
public class ApplyCartCouponUseCaseImpl implements ApplyCartCouponUseCase {

    private static final Logger log = LoggerFactory.getLogger(ApplyCartCouponUseCaseImpl.class);

    private static final String CURRENCY = "EUR";

    private final CartRepository cartRepository;
    private final ProductReplicaRepository productReplicaRepository;
    private final ValidateCouponUseCase validateCoupon;
    private final CartViewProjector projector;

    public ApplyCartCouponUseCaseImpl(CartRepository cartRepository,
                                      ProductReplicaRepository productReplicaRepository,
                                      ValidateCouponUseCase validateCoupon,
                                      CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.productReplicaRepository = productReplicaRepository;
        this.validateCoupon = validateCoupon;
        this.projector = projector;
    }

    @Override
    public CartView execute(String cartId, String code) {
        log.debug("[ApplyCartCoupon] IN  cartId={} code={}", cartId, code);

        var cart = cartRepository.findById(cartId).orElseGet(() -> Cart.empty(cartId));
        var grossTotal = purchasableGross(cart);

        var quote = validateCoupon.execute(code, UUID.fromString(cartId), grossTotal);
        if (!quote.applicable()) {
            throw new CouponRejectedException(quote.reasonCode(), quote.message());
        }
        cart.applyCoupon(quote.code()); // código ya normalizado por promotion
        cartRepository.save(cart);

        var view = projector.project(cart);
        log.info("[ApplyCartCoupon] Cupón {} aplicado al carrito {}", quote.code(), cartId);
        return view;
    }

    /** Total bruto de las líneas comprables — el mismo criterio que la proyección (UC-02). */
    private Money purchasableGross(Cart cart) {
        var productIds = cart.lines().stream().map(CartLine::productId).toList();
        var replicas = productReplicaRepository.findByIds(productIds).stream()
                .collect(Collectors.toMap(ProductReplica::productId, Function.identity()));
        var total = Money.zero(CURRENCY);
        for (var line : cart.lines()) {
            var replica = replicas.get(line.productId());
            if (replica != null && replica.purchasable()) {
                total = total.plus(replica.price().multiply(line.quantity()));
            }
        }
        return total;
    }
}
